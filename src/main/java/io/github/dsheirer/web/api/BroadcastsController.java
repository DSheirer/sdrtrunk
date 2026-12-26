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
import io.github.dsheirer.audio.broadcast.BroadcastConfiguration;
import io.github.dsheirer.audio.broadcast.BroadcastFactory;
import io.github.dsheirer.audio.broadcast.BroadcastFormat;
import io.github.dsheirer.audio.broadcast.BroadcastServerType;
import io.github.dsheirer.web.account.AccountService;
import io.github.dsheirer.web.auth.AccessManager;
import io.github.dsheirer.web.auth.Permission;
import io.github.dsheirer.web.playlist.BroadcastService;
import io.github.dsheirer.web.playlist.BroadcastService.BroadcastStatus;
import io.github.dsheirer.web.playlist.PlaylistService.Versioned;
import io.javalin.config.RoutesConfig;
import io.javalin.http.Context;
import io.javalin.openapi.HttpMethod;
import io.javalin.openapi.OpenApi;
import io.javalin.openapi.OpenApiContent;
import io.javalin.openapi.OpenApiParam;
import io.javalin.openapi.OpenApiRequestBody;
import io.javalin.openapi.OpenApiResponse;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import static io.github.dsheirer.web.api.ApiSupport.API_V1;

/**
 * Broadcast (streaming) configurations of the active playlist: Broadcastify, Icecast, Shoutcast, Rdio Scanner,
 * Thinline Radio and OpenMHz.  A configuration is identified by its name.  Passwords and API keys read as
 * {@value BroadcastService#MASK}; send that back to keep the stored value.
 *
 * Single configurations return their version in the ETag header.  PUT, PATCH and DELETE need it back as If-Match.
 */
public class BroadcastsController
{
    private static final String NAME = "name";
    private final BroadcastService mService;
    private final AccountService mAccountService;

    /**
     * Constructs an instance
     * @param service for the broadcast configurations, or null when they aren't available
     * @param accountService for the audit log
     */
    public BroadcastsController(BroadcastService service, AccountService accountService)
    {
        mService = service;
        mAccountService = accountService;
    }

    public void register(RoutesConfig routes)
    {
        routes.get(API_V1 + "/broadcast-types", this::listTypes, Permission.PLAYLIST_READ);
        routes.get(API_V1 + "/broadcasts", this::list, Permission.PLAYLIST_READ);
        routes.post(API_V1 + "/broadcasts", this::create, Permission.PLAYLIST_WRITE);
        routes.get(API_V1 + "/broadcasts/{name}", this::get, Permission.PLAYLIST_READ);
        routes.put(API_V1 + "/broadcasts/{name}", this::update, Permission.PLAYLIST_WRITE);
        routes.patch(API_V1 + "/broadcasts/{name}", this::patch, Permission.PLAYLIST_WRITE);
        routes.delete(API_V1 + "/broadcasts/{name}", this::delete, Permission.PLAYLIST_WRITE);
        routes.post(API_V1 + "/broadcasts/{name}/enable", this::enable, Permission.STREAMING_CONTROL);
        routes.post(API_V1 + "/broadcasts/{name}/disable", this::disable, Permission.STREAMING_CONTROL);
    }

    @OpenApi(path = API_V1 + "/broadcast-types", methods = HttpMethod.GET, tags = "Broadcasts",
        summary = "Kinds of broadcast configuration, each with its defaults",
        description = "Use defaults as the starting point of a new configuration: set the name and the server " +
            "fields, then POST it to /broadcasts.",
        responses = @OpenApiResponse(status = "200", content = @OpenApiContent(from = BroadcastTypeView[].class)))
    private void listTypes(Context ctx)
    {
        List<BroadcastTypeView> types = new ArrayList<>();

        for(BroadcastServerType serverType: BroadcastServerType.values())
        {
            BroadcastConfiguration defaults = BroadcastFactory.getConfiguration(serverType, BroadcastFormat.MP3);

            if(defaults != null)
            {
                types.add(new BroadcastTypeView(BroadcastService.typeOf(defaults), serverType.toString(),
                    BroadcastService.masked(defaults)));
            }
        }

        ctx.json(new Page<>(types, null));
    }

    /**
     * A kind of broadcast configuration
     * @param type discriminator, the type field of a configuration
     * @param label for display
     * @param defaults default configuration
     */
    public record BroadcastTypeView(String type, String label, JsonNode defaults) {}

    @OpenApi(path = API_V1 + "/broadcasts", methods = HttpMethod.GET, tags = "Broadcasts",
        summary = "Broadcast configurations with their streaming status, in name order",
        responses = @OpenApiResponse(status = "200", content = @OpenApiContent(from = BroadcastStatus[].class)))
    private void list(Context ctx)
    {
        ctx.json(new Page<>(service().list(), null));
    }

    @OpenApi(path = API_V1 + "/broadcasts", methods = HttpMethod.POST, tags = "Broadcasts",
        summary = "Create a broadcast configuration",
        description = "The configuration as in the playlist file, with its type from GET /broadcast-types.  It " +
            "starts streaming when enabled is true.",
        requestBody = @OpenApiRequestBody(content = @OpenApiContent(type = "application/json"), required = true),
        responses = {
            @OpenApiResponse(status = "201", description = "The created configuration"),
            @OpenApiResponse(status = "400", description = "Invalid configuration"),
            @OpenApiResponse(status = "409", description = "The name is taken")
        })
    private void create(Context ctx)
    {
        Versioned<JsonNode> created = service().create(ApiSupport.body(ctx, JsonNode.class));
        String name = created.value().get(NAME).asText();
        audit(ctx, "broadcast.create", name);
        ctx.header("Location", API_V1 + "/broadcasts/" + URLEncoder.encode(name, StandardCharsets.UTF_8)
            .replace("+", "%20"));
        respond(ctx.status(201), created);
    }

    @OpenApi(path = API_V1 + "/broadcasts/{name}", methods = HttpMethod.GET, tags = "Broadcasts",
        summary = "A broadcast configuration, with its version in the ETag header",
        pathParams = @OpenApiParam(name = NAME, required = true),
        responses = @OpenApiResponse(status = "200", description = "The configuration"))
    private void get(Context ctx)
    {
        respond(ctx, service().get(ctx.pathParam(NAME)));
    }

    @OpenApi(path = API_V1 + "/broadcasts/{name}", methods = HttpMethod.PUT, tags = "Broadcasts",
        summary = "Replace a broadcast configuration",
        description = "Needs If-Match.  The type can't change.  The stream restarts with the new configuration.  " +
            "On a rename, aliases that stream to the old name move to the new one unless updateAliases=false.",
        pathParams = @OpenApiParam(name = NAME, required = true),
        queryParams = @OpenApiParam(name = "updateAliases", type = Boolean.class, description = "Default true"),
        headers = @OpenApiParam(name = "If-Match", required = true, description = "ETag from the last GET"),
        requestBody = @OpenApiRequestBody(content = @OpenApiContent(type = "application/json"), required = true),
        responses = {
            @OpenApiResponse(status = "200", description = "The updated configuration"),
            @OpenApiResponse(status = "409", description = "The new name is taken"),
            @OpenApiResponse(status = "412", description = "Changed since it was read"),
            @OpenApiResponse(status = "428", description = "If-Match is missing")
        })
    private void update(Context ctx)
    {
        String name = ctx.pathParam(NAME);
        Versioned<JsonNode> updated = service().update(name, ctx.header("If-Match"),
            ApiSupport.body(ctx, JsonNode.class), updateAliases(ctx));
        audit(ctx, "broadcast.update", describeRename(name, updated));
        respond(ctx, updated);
    }

    @OpenApi(path = API_V1 + "/broadcasts/{name}", methods = HttpMethod.PATCH, tags = "Broadcasts",
        summary = "Change some fields of a broadcast configuration",
        description = "JSON merge patch (RFC 7386): send only the fields to change.  Needs If-Match.",
        pathParams = @OpenApiParam(name = NAME, required = true),
        queryParams = @OpenApiParam(name = "updateAliases", type = Boolean.class, description = "Default true"),
        headers = @OpenApiParam(name = "If-Match", required = true, description = "ETag from the last GET"),
        requestBody = @OpenApiRequestBody(content = @OpenApiContent(type = JsonMergePatch.MEDIA_TYPE),
            required = true),
        responses = {
            @OpenApiResponse(status = "200", description = "The updated configuration"),
            @OpenApiResponse(status = "412", description = "Changed since it was read")
        })
    private void patch(Context ctx)
    {
        String name = ctx.pathParam(NAME);
        Versioned<JsonNode> updated = service().patch(name, ctx.header("If-Match"), JsonMergePatch.body(ctx),
            updateAliases(ctx));
        audit(ctx, "broadcast.update", describeRename(name, updated));
        respond(ctx, updated);
    }

    @OpenApi(path = API_V1 + "/broadcasts/{name}", methods = HttpMethod.DELETE, tags = "Broadcasts",
        summary = "Delete a broadcast configuration, stopping its stream",
        description = "Aliases keep the stream name.",
        pathParams = @OpenApiParam(name = NAME, required = true),
        headers = @OpenApiParam(name = "If-Match", required = true, description = "ETag from the last GET"),
        responses = {
            @OpenApiResponse(status = "204"),
            @OpenApiResponse(status = "412", description = "Changed since it was read")
        })
    private void delete(Context ctx)
    {
        String name = ctx.pathParam(NAME);
        service().delete(name, ctx.header("If-Match"));
        audit(ctx, "broadcast.delete", name);
        ctx.status(204);
    }

    @OpenApi(path = API_V1 + "/broadcasts/{name}/enable", methods = HttpMethod.POST, tags = "Broadcasts",
        summary = "Start streaming", pathParams = @OpenApiParam(name = NAME, required = true),
        responses = @OpenApiResponse(status = "204"))
    private void enable(Context ctx)
    {
        setEnabled(ctx, true);
    }

    @OpenApi(path = API_V1 + "/broadcasts/{name}/disable", methods = HttpMethod.POST, tags = "Broadcasts",
        summary = "Stop streaming", pathParams = @OpenApiParam(name = NAME, required = true),
        responses = @OpenApiResponse(status = "204"))
    private void disable(Context ctx)
    {
        setEnabled(ctx, false);
    }

    private void setEnabled(Context ctx, boolean enabled)
    {
        String name = ctx.pathParam(NAME);

        if(service().setEnabled(name, enabled))
        {
            audit(ctx, enabled ? "broadcast.enable" : "broadcast.disable", name);
        }

        ctx.status(204);
    }

    //Support

    private BroadcastService service()
    {
        if(mService == null)
        {
            throw ApiException.unavailable("Broadcast configurations aren't available");
        }

        return mService;
    }

    private static boolean updateAliases(Context ctx)
    {
        String value = ApiSupport.getTextParam(ctx, "updateAliases");

        if(value == null)
        {
            return true;
        }

        return switch(value.toLowerCase(Locale.ROOT))
        {
            case "true" -> true;
            case "false" -> false;
            default -> throw ApiException.invalid("updateAliases", "must be true or false");
        };
    }

    private static String describeRename(String name, Versioned<JsonNode> updated)
    {
        String updatedName = updated.value().get(NAME).asText();
        return name.equals(updatedName) ? name : name + " -> " + updatedName;
    }

    private static void respond(Context ctx, Versioned<?> versioned)
    {
        ctx.header("ETag", versioned.version());
        ctx.json(versioned.value());
    }

    private void audit(Context ctx, String action, String target)
    {
        mAccountService.audit(AccessManager.principal(ctx).username(), action, target, true, ctx.ip(), null);
    }
}
