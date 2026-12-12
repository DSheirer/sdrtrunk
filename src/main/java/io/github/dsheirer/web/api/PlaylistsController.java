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

import io.github.dsheirer.controller.channel.Channel;
import io.github.dsheirer.controller.channel.ChannelException;
import io.github.dsheirer.database.playlist.PlaylistRecord;
import io.github.dsheirer.playlist.PlaylistManager;
import io.github.dsheirer.playlist.PlaylistStore.PlaylistStoreException;
import io.github.dsheirer.web.account.AccountService;
import io.github.dsheirer.web.auth.AccessManager;
import io.github.dsheirer.web.auth.Permission;
import io.github.dsheirer.web.playlist.ModelThread;
import io.javalin.config.RoutesConfig;
import io.javalin.http.Context;
import io.javalin.openapi.HttpMethod;
import io.javalin.openapi.OpenApi;
import io.javalin.openapi.OpenApiContent;
import io.javalin.openapi.OpenApiParam;
import io.javalin.openapi.OpenApiRequestBody;
import io.javalin.openapi.OpenApiResponse;
import java.io.IOException;
import java.io.InputStream;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import static io.github.dsheirer.web.api.ApiSupport.API_V1;

/**
 * Playlist management: list, create, copy, rename, delete, import and export playlists, and switch the active
 * playlist.  Playlists are addressed by name, which is unique.  The channels and aliases of the active playlist are
 * under /channels and /aliases.
 */
public class PlaylistsController
{
    /**
     * Largest playlist file that can be imported.  Real playlists with tens of thousands of aliases are several MB,
     * more than the request size limit of the other endpoints.
     */
    public static final int MAX_IMPORT_BYTES = 32 * 1024 * 1024;

    private final PlaylistManager mPlaylistManager;
    private final AccountService mAccountService;

    /**
     * Constructs an instance
     * @param playlistManager for the playlists, or null when it isn't available
     * @param accountService for the audit log
     */
    public PlaylistsController(PlaylistManager playlistManager, AccountService accountService)
    {
        mPlaylistManager = playlistManager;
        mAccountService = accountService;
    }

    public void register(RoutesConfig routes)
    {
        routes.get(API_V1 + "/playlists", this::list, Permission.PLAYLIST_READ);
        routes.post(API_V1 + "/playlists", this::create, Permission.PLAYLIST_WRITE);
        routes.post(API_V1 + "/playlists/import", this::importPlaylist, Permission.PLAYLIST_WRITE);
        routes.get(API_V1 + "/playlists/{name}", this::get, Permission.PLAYLIST_READ);
        routes.patch(API_V1 + "/playlists/{name}", this::rename, Permission.PLAYLIST_WRITE);
        routes.delete(API_V1 + "/playlists/{name}", this::delete, Permission.PLAYLIST_WRITE);
        routes.get(API_V1 + "/playlists/{name}/export", this::export, Permission.PLAYLIST_WRITE);
        routes.post(API_V1 + "/playlists/{name}/activate", this::activate, Permission.PLAYLIST_ACTIVATE);
    }

    @OpenApi(path = API_V1 + "/playlists", methods = HttpMethod.GET, tags = "Playlists",
        summary = "Playlists in the database, by name, with the active one marked",
        responses = @OpenApiResponse(status = "200", content = @OpenApiContent(from = PlaylistView[].class)))
    private void list(Context ctx)
    {
        List<PlaylistRecord> playlists = call(() -> manager().getPlaylists());
        String active = manager().getActivePlaylistName();
        ctx.json(new Page<>(playlists.stream().map(playlist -> PlaylistView.of(playlist, active)).toList(), null));
    }

    @OpenApi(path = API_V1 + "/playlists/{name}", methods = HttpMethod.GET, tags = "Playlists",
        summary = "One playlist",
        pathParams = @OpenApiParam(name = "name", required = true),
        responses = {
            @OpenApiResponse(status = "200", content = @OpenApiContent(from = PlaylistView.class)),
            @OpenApiResponse(status = "404", description = "No such playlist")
        })
    private void get(Context ctx)
    {
        ctx.json(find(name(ctx)));
    }

    @OpenApi(path = API_V1 + "/playlists", methods = HttpMethod.POST, tags = "Playlists",
        summary = "Create an empty playlist, or a copy of a playlist (copyOf)",
        requestBody = @OpenApiRequestBody(content = @OpenApiContent(from = CreateRequest.class), required = true),
        responses = {
            @OpenApiResponse(status = "201", content = @OpenApiContent(from = PlaylistView.class)),
            @OpenApiResponse(status = "404", description = "The playlist to copy doesn't exist"),
            @OpenApiResponse(status = "409", description = "The name is taken")
        })
    private void create(Context ctx)
    {
        CreateRequest request = ApiSupport.body(ctx, CreateRequest.class);
        PlaylistRecord created = call(() -> request.copyOf() != null && !request.copyOf().isBlank() ?
            manager().copyPlaylist(request.copyOf(), request.name()) : manager().createPlaylist(request.name()));
        audit(ctx, request.copyOf() != null ? "playlist.copy" : "playlist.create", created.name());
        created(ctx, created.name());
    }

    /**
     * New playlist
     * @param name of the playlist
     * @param copyOf name of the playlist to copy, or null for an empty playlist
     */
    public record CreateRequest(String name, String copyOf) {}

    @OpenApi(path = API_V1 + "/playlists/import", methods = HttpMethod.POST, tags = "Playlists",
        summary = "Import a playlist file as a new playlist",
        description = "The request body is the playlist file (XML), up to 32 MB.",
        queryParams = @OpenApiParam(name = "name", required = true, description = "Name of the new playlist"),
        requestBody = @OpenApiRequestBody(content = @OpenApiContent(type = "application/xml"), required = true),
        responses = {
            @OpenApiResponse(status = "201", content = @OpenApiContent(from = PlaylistView.class)),
            @OpenApiResponse(status = "400", description = "Not a playlist file, or the name isn't valid"),
            @OpenApiResponse(status = "409", description = "The name is taken"),
            @OpenApiResponse(status = "413", description = "Larger than 32 MB")
        })
    private void importPlaylist(Context ctx)
    {
        String name = ctx.queryParam("name");

        if(name == null || name.isBlank())
        {
            throw ApiException.invalid("name", "the name of the new playlist is required");
        }

        byte[] xml = readBody(ctx);
        PlaylistRecord imported = call(() -> manager().importPlaylist(xml, name));
        audit(ctx, "playlist.import", imported.name());
        created(ctx, imported.name());
    }

    @OpenApi(path = API_V1 + "/playlists/{name}", methods = HttpMethod.PATCH, tags = "Playlists",
        summary = "Rename a playlist",
        pathParams = @OpenApiParam(name = "name", required = true),
        requestBody = @OpenApiRequestBody(content = @OpenApiContent(from = RenameRequest.class), required = true),
        responses = {
            @OpenApiResponse(status = "200", content = @OpenApiContent(from = PlaylistView.class)),
            @OpenApiResponse(status = "404", description = "No such playlist"),
            @OpenApiResponse(status = "409", description = "The name is taken")
        })
    private void rename(Context ctx)
    {
        String name = name(ctx);
        RenameRequest request = ApiSupport.body(ctx, RenameRequest.class);

        if(request.name() == null)
        {
            throw ApiException.invalid("name", "the new name is required");
        }

        call(() -> {
            manager().renamePlaylist(name, request.name());
            return null;
        });

        String renamed = request.name().trim();
        audit(ctx, "playlist.rename", name + " -> " + renamed);
        ctx.json(find(renamed));
    }

    /**
     * Playlist changes
     * @param name new name
     */
    public record RenameRequest(String name) {}

    @OpenApi(path = API_V1 + "/playlists/{name}", methods = HttpMethod.DELETE, tags = "Playlists",
        summary = "Delete a playlist.  The active playlist can't be deleted.",
        pathParams = @OpenApiParam(name = "name", required = true),
        responses = {
            @OpenApiResponse(status = "204"),
            @OpenApiResponse(status = "404", description = "No such playlist"),
            @OpenApiResponse(status = "409", description = "The playlist is in use")
        })
    private void delete(Context ctx)
    {
        String name = name(ctx);
        call(() -> {
            manager().deletePlaylist(name);
            return null;
        });
        audit(ctx, "playlist.delete", name);
        ctx.status(204);
    }

    @OpenApi(path = API_V1 + "/playlists/{name}/export", methods = HttpMethod.GET, tags = "Playlists",
        summary = "Download the playlist as a playlist file",
        description = "The file can be imported here, or loaded by older versions of sdrtrunk.  It holds the " +
            "streaming passwords and API keys of the broadcast configurations, so it needs playlist.write.",
        pathParams = @OpenApiParam(name = "name", required = true),
        responses = {
            @OpenApiResponse(status = "200", content = @OpenApiContent(type = "application/xml")),
            @OpenApiResponse(status = "404", description = "No such playlist")
        })
    private void export(Context ctx)
    {
        String name = name(ctx);
        byte[] xml = call(() -> manager().exportPlaylist(name));
        audit(ctx, "playlist.export", name);
        ctx.header("Content-Disposition", "attachment; filename=\"" + fileName(name) + "\"");
        ctx.contentType("application/xml");
        ctx.result(xml);
    }

    @OpenApi(path = API_V1 + "/playlists/{name}/activate", methods = HttpMethod.POST, tags = "Playlists",
        summary = "Make the playlist the active playlist",
        description = "Saves the current playlist, stops its channels and loads this one.  Then starts its " +
            "auto-start channels, unless startAutoStart is false.  An empty body starts them.",
        pathParams = @OpenApiParam(name = "name", required = true),
        requestBody = @OpenApiRequestBody(content = @OpenApiContent(from = ActivateRequest.class)),
        responses = {
            @OpenApiResponse(status = "200", content = @OpenApiContent(from = ActivateResult.class)),
            @OpenApiResponse(status = "404", description = "No such playlist")
        })
    private void activate(Context ctx)
    {
        String name = name(ctx);
        boolean startAutoStart = ctx.body().isBlank() ||
            !Boolean.FALSE.equals(ApiSupport.body(ctx, ActivateRequest.class).startAutoStart());
        find(name);

        ActivateResult result = ModelThread.call(() -> {
            try
            {
                manager().selectPlaylist(name);
            }
            catch(PlaylistStoreException pse)
            {
                throw toApiException(pse);
            }

            List<String> started = new ArrayList<>();
            List<StartFailure> failed = new ArrayList<>();

            if(startAutoStart)
            {
                for(Channel channel: manager().getChannelModel().getAutoStartChannels())
                {
                    try
                    {
                        manager().getChannelProcessingManager().start(channel);
                        started.add(channel.getName());
                    }
                    catch(ChannelException ce)
                    {
                        failed.add(new StartFailure(channel.getUid(), channel.getName(), ce.getMessage()));
                    }
                }
            }

            return new ActivateResult(manager().getActivePlaylistName(), started, failed);
        });

        audit(ctx, "playlist.activate", name);
        ctx.json(result);
    }

    /**
     * Activation options
     * @param startAutoStart false to leave the auto-start channels stopped; default true
     */
    public record ActivateRequest(Boolean startAutoStart) {}

    /**
     * Result of activating a playlist
     * @param active name of the active playlist
     * @param started names of the auto-start channels that started
     * @param failed auto-start channels that couldn't start
     */
    public record ActivateResult(String active, List<String> started, List<StartFailure> failed) {}

    /**
     * An auto-start channel that couldn't start
     */
    public record StartFailure(int id, String name, String error) {}

    /**
     * A playlist
     * @param name unique name, which addresses the playlist
     * @param active true for the playlist that is loaded
     * @param version of the playlist format
     * @param channels count of channels
     * @param aliases count of aliases
     */
    public record PlaylistView(String name, boolean active, int version, String created, long createdMs,
                               String modified, long modifiedMs, long channels, long aliases)
    {
        public static PlaylistView of(PlaylistRecord playlist, String active)
        {
            return new PlaylistView(playlist.name(), playlist.name().equals(active), playlist.version(),
                ApiSupport.iso(playlist.created()), playlist.created(), ApiSupport.iso(playlist.modified()),
                playlist.modified(), playlist.channels(), playlist.aliases());
        }
    }

    //Support

    private PlaylistManager manager()
    {
        if(mPlaylistManager == null)
        {
            throw ApiException.unavailable("The playlists aren't available");
        }

        return mPlaylistManager;
    }

    private static String name(Context ctx)
    {
        return ctx.pathParam("name");
    }

    private PlaylistView find(String name)
    {
        String active = manager().getActivePlaylistName();
        return call(() -> manager().getPlaylists()).stream()
            .filter(playlist -> playlist.name().equals(name))
            .map(playlist -> PlaylistView.of(playlist, active))
            .findFirst()
            .orElseThrow(() -> ApiException.notFound("No playlist named " + name));
    }

    private void created(Context ctx, String name)
    {
        ctx.header("Location", API_V1 + "/playlists/" + URLEncoder.encode(name, StandardCharsets.UTF_8)
            .replace("+", "%20"));
        ctx.status(201).json(find(name));
    }

    /**
     * Reads the request body up to the import limit.
     */
    private static byte[] readBody(Context ctx)
    {
        try(InputStream in = ctx.req().getInputStream())
        {
            byte[] body = in.readNBytes(MAX_IMPORT_BYTES + 1);

            if(body.length > MAX_IMPORT_BYTES)
            {
                throw new ApiException(413, "Content too large", "A playlist file can be up to " +
                    (MAX_IMPORT_BYTES / 1024 / 1024) + " MB");
            }

            if(body.length == 0)
            {
                throw ApiException.badRequest("The request body is empty: send the playlist file");
            }

            return body;
        }
        catch(IOException ioe)
        {
            throw ApiException.badRequest("Unable to read the request body - " + ioe.getMessage());
        }
    }

    /**
     * File name for an exported playlist, without characters that aren't safe in a file name or header
     */
    static String fileName(String name)
    {
        String safe = name.replaceAll("[^A-Za-z0-9._ -]", "_").trim();
        return (safe.isEmpty() ? "playlist" : safe) + ".xml";
    }

    private interface StoreCall<T>
    {
        T call() throws PlaylistStoreException;
    }

    private static <T> T call(StoreCall<T> call)
    {
        try
        {
            return call.call();
        }
        catch(PlaylistStoreException pse)
        {
            throw toApiException(pse);
        }
    }

    private static ApiException toApiException(PlaylistStoreException pse)
    {
        return switch(pse.getReason())
        {
            case NOT_FOUND -> ApiException.notFound(pse.getMessage());
            case CONFLICT -> ApiException.conflict(pse.getMessage());
            case INVALID -> ApiException.badRequest(pse.getMessage());
            case ERROR -> ApiException.unavailable(pse.getMessage());
        };
    }

    private void audit(Context ctx, String action, String target)
    {
        mAccountService.audit(AccessManager.principal(ctx).username(), action, target, true, ctx.ip(), null);
    }
}
