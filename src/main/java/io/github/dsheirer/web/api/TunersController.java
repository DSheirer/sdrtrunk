/*
 * *****************************************************************************
 * Copyright (C) 2014-2026 Dennis Sheirer
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <http://www.gnu.org/licenses/>
 * ****************************************************************************
 */

package io.github.dsheirer.web.api;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.dsheirer.source.SourceException;
import io.github.dsheirer.source.tuner.configuration.TunerConfiguration;
import io.github.dsheirer.web.playlist.PlaylistJson;
import org.slf4j.LoggerFactory;
import io.github.dsheirer.source.tuner.TunerController;
import io.github.dsheirer.source.tuner.manager.DiscoveredTuner;
import io.github.dsheirer.web.account.AccountService;
import io.github.dsheirer.web.auth.AccessManager;
import io.javalin.openapi.OpenApiRequestBody;
import io.github.dsheirer.source.tuner.manager.TunerManager;
import io.github.dsheirer.web.api.RuntimeViews.TunerChannelView;
import io.github.dsheirer.web.api.RuntimeViews.TunerView;
import io.github.dsheirer.web.auth.Permission;
import io.javalin.config.RoutesConfig;
import io.javalin.http.Context;
import io.javalin.openapi.HttpMethod;
import io.javalin.openapi.OpenApi;
import io.javalin.openapi.OpenApiContent;
import io.javalin.openapi.OpenApiParam;
import io.javalin.openapi.OpenApiResponse;
import java.util.List;

import static io.github.dsheirer.web.api.ApiSupport.API_V1;

/**
 * Discovered tuners: /api/v1/tuners.  Reading needs tuner.read; enable, disable and frequency need tuner.control.
 */
public class TunersController
{
    /**
     * Configuration fields that a configuration update leaves unchanged
     */
    private static final List<String> READ_ONLY_FIELDS = List.of("frequency", "uniqueID", "path");

    private final TunerManager mTunerManager;
    private final AccountService mAccountService;

    /**
     * Constructs an instance
     * @param tunerManager with the discovered tuners, or null when it isn't available
     * @param accountService for the audit log
     */
    public TunersController(TunerManager tunerManager, AccountService accountService)
    {
        mTunerManager = tunerManager;
        mAccountService = accountService;
    }

    public void register(RoutesConfig routes)
    {
        routes.get(API_V1 + "/tuners", this::list, Permission.TUNER_READ);
        routes.get(API_V1 + "/tuners/{key}", this::get, Permission.TUNER_READ);
        routes.get(API_V1 + "/tuners/{key}/channels", this::channels, Permission.TUNER_READ);
        routes.post(API_V1 + "/tuners/{key}/enable", this::enable, Permission.TUNER_CONTROL);
        routes.post(API_V1 + "/tuners/{key}/disable", this::disable, Permission.TUNER_CONTROL);
        routes.put(API_V1 + "/tuners/{key}/frequency", this::setFrequency, Permission.TUNER_CONTROL);
        routes.get(API_V1 + "/tuners/{key}/configuration", this::getConfiguration, Permission.TUNER_READ);
        routes.get(API_V1 + "/tuners/{key}/configuration/options", this::getConfigurationOptions,
            Permission.TUNER_READ);
        routes.put(API_V1 + "/tuners/{key}/configuration", this::updateConfiguration, Permission.TUNER_CONTROL);
    }

    @OpenApi(path = API_V1 + "/tuners/{key}/enable", methods = HttpMethod.POST, tags = "Tuners",
        summary = "Enable a tuner for use by sdrtrunk (remembered across restarts)",
        pathParams = @OpenApiParam(name = "key", required = true),
        responses = @OpenApiResponse(status = "200", content = @OpenApiContent(from = TunerView.class)))
    private void enable(Context ctx)
    {
        setEnabled(ctx, true);
    }

    @OpenApi(path = API_V1 + "/tuners/{key}/disable", methods = HttpMethod.POST, tags = "Tuners",
        summary = "Disable a tuner, stopping the channels that use it (remembered across restarts)",
        pathParams = @OpenApiParam(name = "key", required = true),
        responses = @OpenApiResponse(status = "200", content = @OpenApiContent(from = TunerView.class)))
    private void disable(Context ctx)
    {
        setEnabled(ctx, false);
    }

    private void setEnabled(Context ctx, boolean enabled)
    {
        DiscoveredTuner tuner = find(ctx.pathParam("key"));

        if(tuner.getTunerStatus() == io.github.dsheirer.source.tuner.manager.TunerStatus.REMOVED)
        {
            throw ApiException.conflict("The tuner was removed");
        }

        //Starting or stopping a tuner can take a moment; the request waits for it
        tuner.setEnabled(enabled);
        mAccountService.audit(AccessManager.principal(ctx).username(), enabled ? "tuner.enable" : "tuner.disable",
            tuner.getId(), true, ctx.ip(), null);
        ctx.json(TunerView.of(tuner));
    }

    @OpenApi(path = API_V1 + "/tuners/{key}/frequency", methods = HttpMethod.PUT, tags = "Tuners",
        summary = "Tune the tuner's center frequency",
        description = "Refused while channels are using the tuner: they lock its frequency and sample rate.",
        pathParams = @OpenApiParam(name = "key", required = true),
        requestBody = @OpenApiRequestBody(content = @OpenApiContent(from = FrequencyRequest.class), required = true),
        responses = {
            @OpenApiResponse(status = "200", content = @OpenApiContent(from = TunerView.class)),
            @OpenApiResponse(status = "409", description = "Locked by channels, not running, or out of range")
        })
    private void setFrequency(Context ctx)
    {
        FrequencyRequest request = ApiSupport.body(ctx, FrequencyRequest.class);
        DiscoveredTuner tuner = find(ctx.pathParam("key"));

        if(request.frequency() == null || request.frequency() <= 0)
        {
            throw ApiException.invalid("frequency", "is required, in Hz");
        }

        if(!tuner.hasTuner() || !tuner.isAvailable())
        {
            throw ApiException.conflict("The tuner isn't running");
        }

        TunerController controller = tuner.getTuner().getTunerController();

        if(controller.isLockedSampleRate())
        {
            throw ApiException.conflict("Channels are using the tuner, so its frequency is locked");
        }

        if(request.frequency() < controller.getMinimumFrequency() ||
            request.frequency() > controller.getMaximumFrequency())
        {
            throw ApiException.invalid("frequency", "must be from " + controller.getMinimumFrequency() + " to " +
                controller.getMaximumFrequency() + " Hz");
        }

        try
        {
            controller.setFrequency(request.frequency());
        }
        catch(SourceException se)
        {
            throw ApiException.conflict("The tuner couldn't tune: " + se.getMessage());
        }

        if(tuner.hasTunerConfiguration())
        {
            tuner.getTunerConfiguration().setFrequency(controller.getFrequency());
            mTunerManager.saveConfigurations();
        }

        mAccountService.audit(AccessManager.principal(ctx).username(), "tuner.frequency", tuner.getId(), true,
            ctx.ip(), String.valueOf(controller.getFrequency()));
        ctx.json(TunerView.of(tuner));
    }

    /**
     * New center frequency
     * @param frequency in Hz
     */
    public record FrequencyRequest(Long frequency) {}

    @OpenApi(path = API_V1 + "/tuners", methods = HttpMethod.GET, tags = "Tuners",
        summary = "Discovered tuners: USB, network and recording tuners, with their status and tuning",
        responses = @OpenApiResponse(status = "200", content = @OpenApiContent(from = TunerView[].class)))
    private void list(Context ctx)
    {
        ctx.json(new Page<>(getTuners().stream().map(TunerView::of).toList(), null));
    }

    @OpenApi(path = API_V1 + "/tuners/{key}", methods = HttpMethod.GET, tags = "Tuners", summary = "One tuner",
        pathParams = @OpenApiParam(name = "key", required = true, description = "key from the tuner list"),
        responses = {
            @OpenApiResponse(status = "200", content = @OpenApiContent(from = TunerView.class)),
            @OpenApiResponse(status = "404")
        })
    private void get(Context ctx)
    {
        ctx.json(TunerView.of(find(ctx.pathParam("key"))));
    }

    @OpenApi(path = API_V1 + "/tuners/{key}/channels", methods = HttpMethod.GET, tags = "Tuners",
        summary = "Channels currently sourced from the tuner, with their offset from the center frequency",
        pathParams = @OpenApiParam(name = "key", required = true, description = "key from the tuner list"),
        responses = @OpenApiResponse(status = "200", content = @OpenApiContent(from = TunerChannelView[].class)))
    private void channels(Context ctx)
    {
        ctx.json(new Page<>(RuntimeViews.tunerChannels(find(ctx.pathParam("key"))), null));
    }

    @OpenApi(path = API_V1 + "/tuners/{key}/configuration", methods = HttpMethod.GET, tags = "Tuners",
        summary = "The tuner's stored configuration, with its version in the ETag header",
        description = "The same JSON as the tuner configuration file: 'type' names the tuner type (for example " +
            "r820TTunerConfiguration, airspyTunerConfiguration, rspTunerConfiguration), followed by its settings: " +
            "sample rate, gains, bias-T, PPM correction and so on.",
        pathParams = @OpenApiParam(name = "key", required = true, description = "key from the tuner list"),
        responses = {
            @OpenApiResponse(status = "200"),
            @OpenApiResponse(status = "404", description = "No such tuner, or it has no configuration")
        })
    private void getConfiguration(Context ctx)
    {
        DiscoveredTuner tuner = find(ctx.pathParam("key"));

        synchronized(tuner)
        {
            JsonNode configuration = configurationTree(tuner);
            ctx.header("ETag", PlaylistJson.version(configuration));
            ctx.json(configuration);
        }
    }

    @OpenApi(path = API_V1 + "/tuners/{key}/configuration/options", methods = HttpMethod.GET, tags = "Tuners",
        summary = "What can be set in the tuner's configuration",
        description = "Each field of the configuration JSON with its kind (boolean, integer, number, string, enum), " +
            "whether an update ignores it, its range where known, and its choices where it takes one of a list.  " +
            "While the tuner is running (device true) the choices are the ones its device supports, for example " +
            "its sample rates; otherwise they come from the tuner type alone.",
        pathParams = @OpenApiParam(name = "key", required = true, description = "key from the tuner list"),
        responses = {
            @OpenApiResponse(status = "200", content = @OpenApiContent(from = TunerOptions.OptionsView.class)),
            @OpenApiResponse(status = "404", description = "No such tuner, or it has no configuration")
        })
    private void getConfigurationOptions(Context ctx)
    {
        DiscoveredTuner tuner = find(ctx.pathParam("key"));

        synchronized(tuner)
        {
            if(!tuner.hasTunerConfiguration())
            {
                throw ApiException.notFound("The tuner has no configuration");
            }

            TunerController controller = tuner.hasTuner() ? tuner.getTuner().getTunerController() : null;
            ctx.json(TunerOptions.of(tuner.getTunerConfiguration(), controller, READ_ONLY_FIELDS));
        }
    }

    @OpenApi(path = API_V1 + "/tuners/{key}/configuration", methods = HttpMethod.PUT, tags = "Tuners",
        summary = "Change the tuner's configuration and apply it to the running tuner",
        description = "Send the configuration from GET with your changes, and its ETag as If-Match.  The type " +
            "can't change.  'frequency', 'uniqueID' and a recording tuner's 'path' are ignored: tune with " +
            "PUT /tuners/{key}/frequency.  The sample rate can't change while channels are using the tuner.",
        pathParams = @OpenApiParam(name = "key", required = true, description = "key from the tuner list"),
        headers = @OpenApiParam(name = "If-Match", required = true, description = "ETag from the last GET"),
        responses = {
            @OpenApiResponse(status = "200", description = "The configuration as applied, with its new ETag"),
            @OpenApiResponse(status = "400", description = "Unknown fields, bad values or a different type"),
            @OpenApiResponse(status = "409", description = "Sample rate locked by channels, or the tuner refused it"),
            @OpenApiResponse(status = "412", description = "Changed since it was read")
        })
    private void updateConfiguration(Context ctx)
    {
        DiscoveredTuner tuner = find(ctx.pathParam("key"));
        ObjectNode request = requestTree(ctx);

        synchronized(tuner)
        {
            JsonNode current = configurationTree(tuner);
            ApiSupport.checkVersion(ctx.header("If-Match"), PlaylistJson.version(current));
            TunerConfiguration configuration = tuner.getTunerConfiguration();

            if(!current.path("type").equals(request.path("type")))
            {
                throw ApiException.invalid("type", "must stay " + current.path("type").asText());
            }

            //Tuning has its own endpoint, which refuses it while channels lock the frequency.  A recording tuner's
            //file path can't be changed here: it would let a web user point sdrtrunk at any file on this computer.
            for(String readOnly: READ_ONLY_FIELDS)
            {
                if(current.has(readOnly))
                {
                    request.set(readOnly, current.get(readOnly));
                }
                else
                {
                    request.remove(readOnly);
                }
            }

            //Validate on a copy first, so a bad request leaves the configuration unchanged
            parse(request);

            TunerController controller = tuner.hasTuner() ? tuner.getTuner().getTunerController() : null;

            if(controller != null && controller.isLockedSampleRate() &&
                !current.path("sampleRate").equals(request.path("sampleRate")))
            {
                throw ApiException.conflict("Channels are using the tuner, so its sample rate is locked");
            }

            try
            {
                TunerConfigurationJson.merge(configuration, request);
            }
            catch(Exception e)
            {
                throw ApiException.badRequest("The configuration isn't valid: " + e.getMessage());
            }

            if(controller != null)
            {
                try
                {
                    controller.apply(configuration);
                }
                catch(SourceException se)
                {
                    //Put back what was there, in the configuration and on the tuner
                    restore(configuration, current, controller);
                    throw ApiException.conflict("The tuner refused the configuration: " + se.getMessage());
                }
                catch(RuntimeException re)
                {
                    restore(configuration, current, controller);
                    throw ApiException.badRequest("The tuner refused the configuration: " + re.getMessage());
                }

                tuner.getTuner().notifyConfigurationChanged();
            }

            mTunerManager.saveConfigurations();
            mAccountService.audit(AccessManager.principal(ctx).username(), "tuner.configure", tuner.getId(), true,
                ctx.ip(), null);

            JsonNode applied = configurationTree(tuner);
            ctx.header("ETag", PlaylistJson.version(applied));
            ctx.json(applied);
        }
    }

    private static JsonNode configurationTree(DiscoveredTuner tuner)
    {
        if(!tuner.hasTunerConfiguration())
        {
            throw ApiException.notFound("The tuner has no configuration");
        }

        return TunerConfigurationJson.toTree(tuner.getTunerConfiguration());
    }

    private static ObjectNode requestTree(Context ctx)
    {
        String contentType = ctx.contentType();

        if(contentType == null || !contentType.toLowerCase(java.util.Locale.ROOT).startsWith("application/json"))
        {
            throw new ApiException(415, "Unsupported media type", "The request body must be application/json");
        }

        try
        {
            JsonNode node = TunerConfigurationJson.readTree(ctx.body());

            if(node instanceof ObjectNode object)
            {
                return object;
            }
        }
        catch(Exception e)
        {
            throw ApiException.badRequest("The request body isn't JSON: " + e.getMessage());
        }

        throw ApiException.badRequest("The request body must be a JSON object");
    }

    private static TunerConfiguration parse(JsonNode node)
    {
        try
        {
            return TunerConfigurationJson.parse(node);
        }
        catch(Exception e)
        {
            throw ApiException.badRequest("The configuration isn't valid: " + e.getMessage());
        }
    }

    private static void restore(TunerConfiguration configuration, JsonNode previous, TunerController controller)
    {
        try
        {
            TunerConfigurationJson.merge(configuration, previous);
            controller.apply(configuration);
        }
        catch(Exception e)
        {
            LoggerFactory.getLogger(TunersController.class).error("Unable to restore the tuner configuration", e);
        }
    }

    /**
     * Discovered tuners
     * @throws ApiException 503 when tuners aren't available
     */
    public List<DiscoveredTuner> getTuners()
    {
        if(mTunerManager == null)
        {
            throw ApiException.unavailable("Tuners aren't available");
        }

        return mTunerManager.getDiscoveredTunerModel().getDiscoveredTuners();
    }

    private DiscoveredTuner find(String key)
    {
        return getTuners().stream().filter(tuner -> RuntimeViews.tunerKey(tuner).equals(key)).findFirst()
            .orElseThrow(() -> ApiException.notFound("No tuner with key " + key));
    }
}
