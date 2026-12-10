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

import io.github.dsheirer.web.account.AccountService;
import io.github.dsheirer.web.auth.AccessManager;
import io.github.dsheirer.web.auth.Permission;
import io.github.dsheirer.web.playlist.ChannelMapService;
import io.github.dsheirer.web.playlist.ChannelMapService.ChannelMapConfig;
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
import java.util.Locale;

import static io.github.dsheirer.web.api.ApiSupport.API_V1;

/**
 * Channel maps of the active playlist, which turn the channel numbers of an MPT-1327 system into frequencies.  A map
 * is identified by its name (ignoring case).  Single maps return their version in the ETag header.  PUT, PATCH and
 * DELETE need it back as If-Match.
 */
public class ChannelMapsController
{
    private static final String NAME = "name";
    private final ChannelMapService mService;
    private final AccountService mAccountService;

    /**
     * Constructs an instance
     * @param service for the channel maps, or null when they aren't available
     * @param accountService for the audit log
     */
    public ChannelMapsController(ChannelMapService service, AccountService accountService)
    {
        mService = service;
        mAccountService = accountService;
    }

    public void register(RoutesConfig routes)
    {
        routes.get(API_V1 + "/channel-maps", this::list, Permission.PLAYLIST_READ);
        routes.post(API_V1 + "/channel-maps", this::create, Permission.PLAYLIST_WRITE);
        routes.get(API_V1 + "/channel-maps/{name}", this::get, Permission.PLAYLIST_READ);
        routes.put(API_V1 + "/channel-maps/{name}", this::update, Permission.PLAYLIST_WRITE);
        routes.patch(API_V1 + "/channel-maps/{name}", this::patch, Permission.PLAYLIST_WRITE);
        routes.delete(API_V1 + "/channel-maps/{name}", this::delete, Permission.PLAYLIST_WRITE);
    }

    @OpenApi(path = API_V1 + "/channel-maps", methods = HttpMethod.GET, tags = "Channel Maps",
        summary = "Channel maps in name order",
        responses = @OpenApiResponse(status = "200", content = @OpenApiContent(from = ChannelMapConfig[].class)))
    private void list(Context ctx)
    {
        ctx.json(new Page<>(service().list().stream().map(Versioned::value).toList(), null));
    }

    @OpenApi(path = API_V1 + "/channel-maps", methods = HttpMethod.POST, tags = "Channel Maps",
        summary = "Create a channel map",
        requestBody = @OpenApiRequestBody(content = @OpenApiContent(from = ChannelMapConfig.class), required = true),
        responses = {
            @OpenApiResponse(status = "201", content = @OpenApiContent(from = ChannelMapConfig.class)),
            @OpenApiResponse(status = "400", description = "Invalid, for example overlapping ranges"),
            @OpenApiResponse(status = "409", description = "The name is taken")
        })
    private void create(Context ctx)
    {
        Versioned<ChannelMapConfig> created = service().create(ApiSupport.body(ctx, ChannelMapConfig.class));
        audit(ctx, "channelmap.create", created.value().name());
        ctx.header("Location", API_V1 + "/channel-maps/" + URLEncoder.encode(created.value().name(),
            StandardCharsets.UTF_8).replace("+", "%20"));
        respond(ctx.status(201), created);
    }

    @OpenApi(path = API_V1 + "/channel-maps/{name}", methods = HttpMethod.GET, tags = "Channel Maps",
        summary = "A channel map, with its version in the ETag header",
        pathParams = @OpenApiParam(name = NAME, required = true),
        responses = @OpenApiResponse(status = "200", content = @OpenApiContent(from = ChannelMapConfig.class)))
    private void get(Context ctx)
    {
        respond(ctx, service().get(ctx.pathParam(NAME)));
    }

    @OpenApi(path = API_V1 + "/channel-maps/{name}", methods = HttpMethod.PUT, tags = "Channel Maps",
        summary = "Replace a channel map",
        description = "Needs If-Match.  A running channel uses the change after a restart.  On a rename, channels " +
            "that use the old name move to the new one unless updateChannels=false.",
        pathParams = @OpenApiParam(name = NAME, required = true),
        queryParams = @OpenApiParam(name = "updateChannels", type = Boolean.class, description = "Default true"),
        headers = @OpenApiParam(name = "If-Match", required = true, description = "ETag from the last GET"),
        requestBody = @OpenApiRequestBody(content = @OpenApiContent(from = ChannelMapConfig.class), required = true),
        responses = {
            @OpenApiResponse(status = "200", content = @OpenApiContent(from = ChannelMapConfig.class)),
            @OpenApiResponse(status = "409", description = "The new name is taken"),
            @OpenApiResponse(status = "412", description = "Changed since it was read"),
            @OpenApiResponse(status = "428", description = "If-Match is missing")
        })
    private void update(Context ctx)
    {
        String name = ctx.pathParam(NAME);
        Versioned<ChannelMapConfig> updated = service().update(name, ctx.header("If-Match"),
            ApiSupport.body(ctx, ChannelMapConfig.class), updateChannels(ctx));
        audit(ctx, "channelmap.update", describe(name, updated));
        respond(ctx, updated);
    }

    @OpenApi(path = API_V1 + "/channel-maps/{name}", methods = HttpMethod.PATCH, tags = "Channel Maps",
        summary = "Change some fields of a channel map",
        description = "JSON merge patch (RFC 7386): send only the fields to change.  ranges is replaced whole.  " +
            "Needs If-Match.",
        pathParams = @OpenApiParam(name = NAME, required = true),
        queryParams = @OpenApiParam(name = "updateChannels", type = Boolean.class, description = "Default true"),
        headers = @OpenApiParam(name = "If-Match", required = true, description = "ETag from the last GET"),
        requestBody = @OpenApiRequestBody(content = @OpenApiContent(from = ChannelMapConfig.class,
            type = JsonMergePatch.MEDIA_TYPE), required = true),
        responses = {
            @OpenApiResponse(status = "200", content = @OpenApiContent(from = ChannelMapConfig.class)),
            @OpenApiResponse(status = "412", description = "Changed since it was read")
        })
    private void patch(Context ctx)
    {
        String name = ctx.pathParam(NAME);
        Versioned<ChannelMapConfig> updated = service().patch(name, ctx.header("If-Match"),
            JsonMergePatch.body(ctx), updateChannels(ctx));
        audit(ctx, "channelmap.update", describe(name, updated));
        respond(ctx, updated);
    }

    @OpenApi(path = API_V1 + "/channel-maps/{name}", methods = HttpMethod.DELETE, tags = "Channel Maps",
        summary = "Delete a channel map", description = "Channels that use it keep the name.",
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
        audit(ctx, "channelmap.delete", name);
        ctx.status(204);
    }

    //Support

    private ChannelMapService service()
    {
        if(mService == null)
        {
            throw ApiException.unavailable("Channel maps aren't available");
        }

        return mService;
    }

    private static boolean updateChannels(Context ctx)
    {
        String value = ApiSupport.getTextParam(ctx, "updateChannels");

        if(value == null)
        {
            return true;
        }

        return switch(value.toLowerCase(Locale.ROOT))
        {
            case "true" -> true;
            case "false" -> false;
            default -> throw ApiException.invalid("updateChannels", "must be true or false");
        };
    }

    private static String describe(String name, Versioned<ChannelMapConfig> updated)
    {
        //The name in the URL ignores case, so only a different stored name is a rename
        return name.equalsIgnoreCase(updated.value().name()) ? updated.value().name() :
            name + " -> " + updated.value().name();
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
