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

package io.github.dsheirer.web.playlist;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.dsheirer.alias.AliasModel;
import io.github.dsheirer.audio.broadcast.AbstractAudioBroadcaster;
import io.github.dsheirer.audio.broadcast.BroadcastConfiguration;
import io.github.dsheirer.audio.broadcast.BroadcastEvent;
import io.github.dsheirer.audio.broadcast.BroadcastModel;
import io.github.dsheirer.audio.broadcast.BroadcastState;
import io.github.dsheirer.audio.broadcast.ConfiguredBroadcast;
import io.github.dsheirer.web.api.ApiException;
import io.github.dsheirer.web.api.ApiSupport;
import io.github.dsheirer.web.api.JsonMergePatch;
import io.github.dsheirer.web.auth.PasswordHasher;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Set;

/**
 * Web API edits to the broadcast (streaming) configurations of the active playlist.  A configuration is identified by
 * its name, which is unique in the playlist and which aliases use to pick the streams for their audio.
 *
 * The representation is the configuration as stored in the playlist file, for example {"type":
 * "icecastHTTPConfiguration", "name": "County Fire", "host": ...}.  Passwords and API keys are never returned: they
 * read as {@link #MASK}, and a request that sends the mask back keeps the stored value.  Every change runs on the
 * {@link ModelThread} and goes through the broadcast model as a desktop edit does: the stream's broadcaster restarts
 * with the new configuration, the playlist saves and an open desktop editor sees the change.
 */
public class BroadcastService
{
    /**
     * Value of a secret field (password, API key) that is set.  Send it back to keep the stored value.
     */
    public static final String MASK = "********";

    /**
     * Fields that hold credentials
     */
    private static final Set<String> SECRET_FIELDS = Set.of("password", "api_key");

    /**
     * Mixed into the version hash of the secrets, so a version (which any reader sees) can't be used to guess them.
     * New on each run: the versions change across a restart, which only makes a client read again.
     */
    private static final String SECRET_SALT;

    static
    {
        byte[] salt = new byte[16];
        new SecureRandom().nextBytes(salt);
        SECRET_SALT = Base64.getEncoder().encodeToString(salt);
    }

    private final BroadcastModel mBroadcastModel;
    private final AliasModel mAliasModel;

    /**
     * Constructs an instance
     * @param broadcastModel with the broadcast configurations
     * @param aliasModel with the aliases that stream to the configurations
     */
    public BroadcastService(BroadcastModel broadcastModel, AliasModel aliasModel)
    {
        mBroadcastModel = broadcastModel;
        mAliasModel = aliasModel;
    }

    /**
     * A broadcast configuration with its streaming status
     * @param name of the configuration
     * @param type of the configuration, as in the playlist file, for example icecastHTTPConfiguration
     * @param serverType label of the server type, for example "Icecast 2 (v2.4+)"
     * @param enabled true when it streams
     * @param state of the broadcaster, for example CONNECTED, or null when it isn't running
     * @param lastError last error state, or null
     * @param streamed calls streamed since it started
     * @param queued calls waiting to be streamed
     * @param aged calls dropped from the queue as too old
     * @param duplicates duplicate calls not streamed
     * @param errors calls that failed to stream
     */
    public record BroadcastStatus(String name, String type, String serverType, boolean enabled, String state,
                                  String lastError, int streamed, int queued, int aged, int duplicates, int errors) {}

    /**
     * Broadcast configurations with their status, in name order.
     */
    public List<BroadcastStatus> list()
    {
        return ModelThread.call(() -> {
            List<BroadcastStatus> statuses = new ArrayList<>();

            for(ConfiguredBroadcast configured: mBroadcastModel.getConfiguredBroadcasts())
            {
                statuses.add(status(configured));
            }

            statuses.sort((a, b) -> String.CASE_INSENSITIVE_ORDER.compare(String.valueOf(a.name()),
                String.valueOf(b.name())));
            return statuses;
        });
    }

    private static BroadcastStatus status(ConfiguredBroadcast configured)
    {
        BroadcastConfiguration configuration = configured.getBroadcastConfiguration();
        AbstractAudioBroadcaster<?> broadcaster = configured.getAudioBroadcaster();
        BroadcastState state = broadcaster != null ? broadcaster.getBroadcastState() : null;
        BroadcastState lastError = broadcaster != null ? broadcaster.getLastBadBroadcastState() : null;

        return new BroadcastStatus(configuration.getName(), typeOf(configuration),
            configuration.getBroadcastServerType().toString(), configuration.isEnabled(),
            state != null ? state.name() : null, lastError != null ? lastError.name() : null,
            broadcaster != null ? broadcaster.getStreamedAudioCount() : 0,
            broadcaster != null ? broadcaster.getAudioQueueSize() : 0,
            broadcaster != null ? broadcaster.getAgedOffAudioCount() : 0,
            broadcaster != null ? broadcaster.getDuplicateRejectedAudioCount() : 0,
            broadcaster != null ? broadcaster.getAudioErrorCount() : 0);
    }

    public PlaylistService.Versioned<JsonNode> get(String name)
    {
        return ModelThread.call(() -> versioned(find(name)));
    }

    /**
     * Creates a configuration.  It starts streaming when it is enabled.
     * @throws ApiException 409 when the name is taken
     */
    public PlaylistService.Versioned<JsonNode> create(JsonNode request)
    {
        return ModelThread.call(() -> {
            BroadcastConfiguration configuration = parse(request, null);
            checkName(configuration.getName(), null);
            mBroadcastModel.addBroadcastConfiguration(configuration);
            return versioned(configuration);
        });
    }

    /**
     * Replaces a configuration.  Its broadcaster restarts with the new configuration.
     * @param updateAliases on a rename, also change the aliases that stream to the old name
     */
    public PlaylistService.Versioned<JsonNode> update(String name, String ifMatch, JsonNode request,
                                                      boolean updateAliases)
    {
        return ModelThread.call(() -> {
            BroadcastConfiguration configuration = find(name);
            ApiSupport.checkVersion(ifMatch, version(configuration));
            return apply(configuration, request, updateAliases);
        });
    }

    /**
     * Changes only the fields in the patch (JSON merge patch of the configuration).
     */
    public PlaylistService.Versioned<JsonNode> patch(String name, String ifMatch, JsonNode patch,
                                                     boolean updateAliases)
    {
        return ModelThread.call(() -> {
            BroadcastConfiguration configuration = find(name);
            ApiSupport.checkVersion(ifMatch, version(configuration));

            if(patch.has("type") && !patch.get("type").equals(tree(configuration).get("type")))
            {
                throw ApiException.invalid("type", "can't change: create a new configuration instead");
            }

            return apply(configuration, JsonMergePatch.apply(masked(configuration), patch), updateAliases);
        });
    }

    private PlaylistService.Versioned<JsonNode> apply(BroadcastConfiguration configuration, JsonNode request,
                                                      boolean updateAliases)
    {
        BroadcastConfiguration parsed = parse(request, configuration);
        checkName(parsed.getName(), configuration);

        String previousName = configuration.getName();
        PlaylistJson.update(configuration, tree(parsed));

        if(updateAliases && previousName != null && !previousName.equals(configuration.getName()))
        {
            mAliasModel.updateBroadcastChannel(previousName, configuration.getName());
        }

        //Restarts the broadcaster, saves the playlist and notifies an open editor, as a desktop save does
        mBroadcastModel.process(new BroadcastEvent(configuration, BroadcastEvent.Event.CONFIGURATION_CHANGE));
        return versioned(configuration);
    }

    /**
     * Starts or stops streaming.
     * @return true when it changed
     */
    public boolean setEnabled(String name, boolean enabled)
    {
        return ModelThread.call(() -> {
            BroadcastConfiguration configuration = find(name);

            if(configuration.isEnabled() == enabled)
            {
                return false;
            }

            configuration.setEnabled(enabled);
            mBroadcastModel.process(new BroadcastEvent(configuration, BroadcastEvent.Event.CONFIGURATION_CHANGE));
            return true;
        });
    }

    /**
     * Deletes the configuration, stopping its broadcaster.  Aliases keep the stream name.
     */
    public void delete(String name, String ifMatch)
    {
        ModelThread.call(() -> {
            BroadcastConfiguration configuration = find(name);
            ApiSupport.checkVersion(ifMatch, version(configuration));
            mBroadcastModel.removeBroadcastConfiguration(configuration);
            return null;
        });
    }

    /**
     * Version (ETag) of a configuration.  The desktop streaming editor uses this to notice edits made elsewhere.
     */
    public static String version(BroadcastConfiguration configuration)
    {
        ObjectNode secrets = tree(configuration).deepCopy();
        secrets.retain(SECRET_FIELDS);
        return PlaylistJson.version(List.of(masked(configuration),
            PasswordHasher.sha256(SECRET_SALT + secrets.toString())));
    }

    /**
     * The configuration's representation, with the secrets masked.
     */
    public static JsonNode masked(BroadcastConfiguration configuration)
    {
        ObjectNode tree = (ObjectNode)tree(configuration);

        for(String field: SECRET_FIELDS)
        {
            JsonNode value = tree.get(field);

            if(value != null && value.isTextual() && !value.asText().isEmpty())
            {
                tree.put(field, MASK);
            }
        }

        return tree;
    }

    /**
     * Type discriminator of the configuration, as in the playlist file
     */
    public static String typeOf(BroadcastConfiguration configuration)
    {
        JsonNode type = tree(configuration).get("type");
        return type != null ? type.asText() : null;
    }

    /**
     * Validates and parses a request.
     * @param request representation
     * @param current configuration that the request replaces, or null for a new one: supplies the secrets sent back
     * as the mask, and the type must stay the same
     * @throws ApiException 400 when it isn't valid
     */
    private static BroadcastConfiguration parse(JsonNode request, BroadcastConfiguration current)
    {
        if(request == null || !request.isObject())
        {
            throw ApiException.badRequest("The request body must be a broadcast configuration object");
        }

        ObjectNode tree = request.deepCopy();

        if(!tree.hasNonNull("type"))
        {
            throw ApiException.invalid("type", "is required, for example icecastHTTPConfiguration");
        }

        JsonNode stored = current != null ? tree(current) : null;

        if(stored != null && !tree.get("type").equals(stored.get("type")))
        {
            throw ApiException.invalid("type", "can't change: create a new configuration instead");
        }

        for(String field: SECRET_FIELDS)
        {
            JsonNode value = tree.get(field);

            if(value != null && MASK.equals(value.asText()))
            {
                if(stored != null && stored.has(field))
                {
                    tree.set(field, stored.get(field));
                }
                else
                {
                    tree.remove(field);
                }
            }
        }

        BroadcastConfiguration parsed = PlaylistJson.fromTree(tree, BroadcastConfiguration.class, "configuration");
        List<ApiException.FieldError> errors = new ArrayList<>();

        if(parsed.getName() == null || parsed.getName().isBlank())
        {
            errors.add(new ApiException.FieldError("name", "is required"));
        }
        else
        {
            parsed.setName(parsed.getName().trim());
        }

        if(parsed.getPort() < 0 || parsed.getPort() > 65535)
        {
            errors.add(new ApiException.FieldError("port", "must be 0 to 65535"));
        }

        if(parsed.getDelay() < 0)
        {
            errors.add(new ApiException.FieldError("delay", "must be 0 or more"));
        }

        if(parsed.getMaximumRecordingAge() < 0)
        {
            errors.add(new ApiException.FieldError("maximum_recording_age", "must be 0 or more"));
        }

        if(!errors.isEmpty())
        {
            throw ApiException.invalid(errors);
        }

        return parsed;
    }

    /**
     * @throws ApiException 409 when another configuration has the name
     */
    private void checkName(String name, BroadcastConfiguration configuration)
    {
        if(!mBroadcastModel.isUniqueName(name, configuration))
        {
            throw ApiException.conflict("A broadcast configuration named '" + name + "' already exists");
        }
    }

    private BroadcastConfiguration find(String name)
    {
        BroadcastConfiguration configuration = name != null ? mBroadcastModel.getBroadcastConfiguration(name) : null;

        if(configuration == null)
        {
            throw ApiException.notFound("No broadcast configuration named '" + name + "'");
        }

        return configuration;
    }

    /**
     * JSON of a configuration as the playlist file has it
     */
    private static JsonNode tree(BroadcastConfiguration configuration)
    {
        return PlaylistJson.toTree(configuration, BroadcastConfiguration.class);
    }

    private static PlaylistService.Versioned<JsonNode> versioned(BroadcastConfiguration configuration)
    {
        return new PlaylistService.Versioned<>(masked(configuration), version(configuration));
    }
}
