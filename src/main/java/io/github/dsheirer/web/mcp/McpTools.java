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

package io.github.dsheirer.web.mcp;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.dsheirer.database.call.CallType;
import io.github.dsheirer.database.event.EventCategory;
import io.github.dsheirer.module.decode.DecoderType;
import io.github.dsheirer.protocol.Protocol;
import io.github.dsheirer.source.tuner.manager.DiscoveredTuner;
import io.github.dsheirer.web.api.ApiException;
import io.github.dsheirer.web.api.ChannelsController;
import io.github.dsheirer.web.api.Page;
import io.github.dsheirer.web.api.RecordsController;
import io.github.dsheirer.web.api.RuntimeViews;
import io.github.dsheirer.web.api.RuntimeViews.ChannelStatusView;
import io.github.dsheirer.web.api.RuntimeViews.TunerView;
import io.github.dsheirer.web.api.SystemController;
import io.github.dsheirer.web.api.TunersController;
import io.github.dsheirer.web.auth.Permission;
import io.github.dsheirer.web.auth.Principal;
import io.github.dsheirer.web.playlist.PlaylistConfig.AliasConfig;
import io.github.dsheirer.web.playlist.PlaylistService;
import io.github.dsheirer.web.playlist.PlaylistService.Versioned;
import io.modelcontextprotocol.common.McpTransportContext;
import io.modelcontextprotocol.server.McpStatelessServerFeatures.SyncToolSpecification;
import io.modelcontextprotocol.spec.McpSchema;
import io.modelcontextprotocol.spec.McpSchema.CallToolResult;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.function.LongSupplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The tools of the MCP endpoint.  Each tool calls the same code as the web API endpoint it mirrors and requires the
 * same permissions.  A tool that the caller's token can't use is left out of the tool list and refused when called.
 *
 * Tool arguments use snake_case names and are passed to the web API filters under their camelCase names, so the
 * tools validate input exactly as the API does.  Results are compact JSON text without null fields.  Text decoded from
 * radio transmissions (talker aliases, event details) is moved under an 'untrusted' key so that the client can tell it
 * apart from sdrtrunk's own data.
 */
public class McpTools
{
    private static final Logger LOGGER = LoggerFactory.getLogger(McpTools.class);
    static final int DEFAULT_LIMIT = 25;
    static final int MAX_LIMIT = 100;
    static final int MAX_CHANNEL_LIMIT = 500;
    /**
     * Fields decoded from radio transmissions, moved under 'untrusted' in tool results
     */
    static final Set<String> UNTRUSTED_FIELDS = Set.of("talkerAlias", "details");
    private static final String UNTRUSTED = "untrusted";
    private static final Pattern DURATION = Pattern.compile("(\\d{1,6})\\s*([smhdw])");
    private static final String TIME_DESCRIPTION = "ISO-8601 time (2026-12-10T14:00:00Z), epoch milliseconds, or a " +
        "duration before now: 30m, 2h, 7d";

    private final ObjectMapper mMapper;
    private final SystemController mSystem;
    private final TunersController mTuners;
    private final ChannelsController mChannels;
    private final RecordsController mRecords;
    private final PlaylistService mPlaylist;
    private final LongSupplier mClock;
    private final Map<String,Set<Permission>> mPermissions = new LinkedHashMap<>();
    private final List<SyncToolSpecification> mSpecifications = new ArrayList<>();

    /**
     * Constructs an instance
     * @param mapper for JSON, copied so that results leave out null fields
     * @param system for the instance information
     * @param tuners for the tuners
     * @param channels for the channels and their state
     * @param records for the stored calls and events
     * @param playlist for the aliases, or null when the playlist isn't available
     * @param clock for 'now' in relative times
     */
    public McpTools(ObjectMapper mapper, SystemController system, TunersController tuners, ChannelsController channels,
                    RecordsController records, PlaylistService playlist, LongSupplier clock)
    {
        mMapper = mapper.copy().setSerializationInclusion(JsonInclude.Include.NON_NULL);
        mSystem = system;
        mTuners = tuners;
        mChannels = channels;
        mRecords = records;
        mPlaylist = playlist;
        mClock = clock;
        createTools();
    }

    /**
     * Tool specifications for the MCP server
     */
    public List<SyncToolSpecification> getSpecifications()
    {
        return List.copyOf(mSpecifications);
    }

    /**
     * Indicates if the caller has every permission the tool requires
     * @param principal of the request, or null
     * @param tool name
     */
    public boolean isVisible(Principal principal, String tool)
    {
        Set<Permission> required = mPermissions.get(tool);
        return principal != null && required != null && required.stream().allMatch(principal::has);
    }

    private void createTools()
    {
        add("get_system_overview", "System overview",
            "Start here.  sdrtrunk version, uptime, memory, database, the server's current time, a summary of the " +
                "tuners (when the token can read tuners) and of the channels and live activity (when it can read the " +
                "playlist).",
            schema(), Set.of(Permission.AUTHENTICATED), this::systemOverview);

        add("list_tuners", "List tuners",
            "Tuners that sdrtrunk discovered (USB, network and recording tuners): status, error message, center " +
                "frequency, sample rate, usable bandwidth and PPM correction.  Optionally the channels each tuner " +
                "is feeding, with their offset from the center frequency.",
            schema(property("include_channels", "boolean", "Also list the channels sourced from each tuner")),
            Set.of(Permission.TUNER_READ), this::listTuners);

        add("list_channels", "List channels",
            "Channel configurations in the active playlist, in id order, with their decoder, frequencies, alias list " +
                "and whether they are processing (running) now.  Filters are optional.",
            schema(property("system", "string", "System name, ignoring case"),
                property("site", "string", "Site name, ignoring case"),
                enumProperty("decoder", "Decoder type", names(DecoderType.values())),
                property("processing", "boolean", "Only channels that are running (true) or stopped (false)"),
                property("auto_start", "boolean", "Only channels that start automatically (true) or not (false)"),
                limitProperty(50, MAX_CHANNEL_LIMIT), cursorProperty()),
            Set.of(Permission.PLAYLIST_READ), this::listChannels);

        add("get_channel_status", "Get channel status",
            "Live state of running channels: one entry per timeslot, including the traffic channels a control " +
                "channel started.  Shows the decoder state (IDLE, CALL, CONTROL, ENCRYPTED, FADE, TEARDOWN ...), " +
                "frequency, and the talkgroup and radio of a call in progress.  Without channel_id, every running " +
                "channel.",
            schema(property("channel_id", "integer", "Channel id from list_channels")),
            Set.of(Permission.PLAYLIST_READ), this::channelStatus);

        add("search_calls", "Search calls",
            "Stored calls (call history), newest first.  Filters are optional and combine with AND.  Use to/from " +
                "for text or number matches and to_value for one exact talkgroup or radio number, which also " +
                "finds calls where it was patched into a patch group.",
            schema(property("to", "string", "Talkgroup, patch group or radio called: number, or text in its alias " +
                    "or formatted value"),
                property("to_value", "integer", "Exactly this talkgroup or radio number; not with to"),
                property("from", "string", "Radio that transmitted: number or text"),
                property("talker_alias", "string", "Text in the talker alias"),
                enumProperty("protocol", "Radio protocol", names(Protocol.values())),
                enumProperty("type", "Call type", names(CallType.values())),
                property("system", "string", "Text in the system name"),
                property("since", "string", "Calls that started at or after this time: " + TIME_DESCRIPTION),
                property("until", "string", "Calls that started at or before this time: " + TIME_DESCRIPTION),
                limitProperty(DEFAULT_LIMIT, MAX_LIMIT), cursorProperty()),
            Set.of(Permission.EVENTS_READ), this::searchCalls);

        add("get_call", "Get call",
            "One stored call by id: talkgroup and radio with their aliases, patched talkgroups, duration, " +
                "encryption, and whether its audio recording is available.",
            schema(List.of("id"), property("id", "integer", "Call id from search_calls")),
            Set.of(Permission.EVENTS_READ), this::getCall);

        add("search_events", "Search decode events",
            "Stored decode events, newest first: calls, encrypted calls, data, commands, registrations and others, " +
                "as shown in the Events tab.  Filters are optional and combine with AND.",
            schema(property("talkgroup", "string", "TO talkgroup or patch group: number or text"),
                property("radio", "string", "Radio in either role: number or text"),
                enumProperty("category", "Event category", names(EventCategory.values())),
                property("type", "string", "Decode event type, for example CALL_GROUP, REGISTER, GPS"),
                enumProperty("protocol", "Radio protocol", names(Protocol.values())),
                property("system", "string", "Text in the system name"),
                property("details", "string", "Text in the event details"),
                property("since", "string", "Events that started at or after this time: " + TIME_DESCRIPTION),
                property("until", "string", "Events that started at or before this time: " + TIME_DESCRIPTION),
                limitProperty(DEFAULT_LIMIT, MAX_LIMIT), cursorProperty()),
            Set.of(Permission.EVENTS_READ), this::searchEvents);

        add("list_aliases", "List aliases",
            "The alias lists with their alias counts, and the aliases in id order: name, group, color, the " +
                "talkgroup and radio identifiers they match, and their actions (priority, mute, record, stream).",
            schema(property("alias_list", "string", "Only aliases in this alias list"),
                limitProperty(DEFAULT_LIMIT, MAX_LIMIT), cursorProperty()),
            Set.of(Permission.PLAYLIST_READ), this::listAliases);
    }

    //------------------------------------------------------------------------------------------------------------------
    // Tools
    //------------------------------------------------------------------------------------------------------------------

    private Object systemOverview(Principal principal, Arguments arguments)
    {
        Map<String,Object> overview = new LinkedHashMap<>();
        overview.put("serverTime", Instant.ofEpochMilli(mClock.getAsLong()).toString());
        overview.put("system", mSystem.getSystemView());

        if(principal.has(Permission.TUNER_READ))
        {
            overview.put("tuners", optional(() -> mTuners.getTuners().stream().map(tuner -> {
                TunerView view = TunerView.of(tuner);
                Map<String,Object> summary = new LinkedHashMap<>();
                summary.put("key", view.key());
                summary.put("name", view.name());
                summary.put("status", view.status());
                summary.put("error", view.error());
                summary.put("frequency", view.frequency());
                summary.put("channelCount", view.channelCount());
                return summary;
            }).toList()));
        }

        if(principal.has(Permission.PLAYLIST_READ))
        {
            overview.put("channels", optional(() -> {
                Page<RuntimeViews.ChannelView> all = mChannels.list(name -> null, null, Integer.MAX_VALUE - 1);
                List<ChannelStatusView> statuses = mChannels.getStatus();
                Map<String,Integer> states = new TreeMap<>();

                for(ChannelStatusView status: statuses)
                {
                    states.merge(status.state() != null ? status.state() : "UNKNOWN", 1, Integer::sum);
                }

                Map<String,Object> summary = new LinkedHashMap<>();
                summary.put("configured", all.items().size());
                summary.put("processing", all.items().stream().filter(RuntimeViews.ChannelView::processing).count());
                summary.put("timeslotStates", states);
                summary.put("callsInProgress", statuses.stream().filter(status -> status.to() != null &&
                    ("CALL".equals(status.state()) || "ENCRYPTED".equals(status.state()))).count());
                return summary;
            }));
        }

        return overview;
    }

    private Object listTuners(Principal principal, Arguments arguments)
    {
        boolean includeChannels = arguments.flag("include_channels");
        List<Object> tuners = new ArrayList<>();

        for(DiscoveredTuner tuner: mTuners.getTuners())
        {
            if(includeChannels)
            {
                ObjectNode node = mMapper.valueToTree(TunerView.of(tuner));
                node.set("channels", mMapper.valueToTree(RuntimeViews.tunerChannels(tuner)));
                tuners.add(node);
            }
            else
            {
                tuners.add(TunerView.of(tuner));
            }
        }

        return Map.of("tuners", tuners);
    }

    private Object listChannels(Principal principal, Arguments arguments)
    {
        int limit = arguments.limit(50, MAX_CHANNEL_LIMIT);
        Long cursor = arguments.cursor();
        return mChannels.list(arguments.parameters(Map.of("auto_start", "autoStart")), cursor, limit);
    }

    private Object channelStatus(Principal principal, Arguments arguments)
    {
        Long id = arguments.integer("channel_id");
        return id != null ? mChannels.getStatus(id) : Map.of("timeslots", mChannels.getStatus());
    }

    private Object searchCalls(Principal principal, Arguments arguments)
    {
        int limit = arguments.limit(DEFAULT_LIMIT, MAX_LIMIT);
        int offset = RecordsController.getOffset(arguments.cursor());
        return mRecords.searchCalls(arguments.times(arguments.parameters(Map.of("to_value", "toValue",
            "talker_alias", "talkerAlias"))), offset, limit);
    }

    private Object getCall(Principal principal, Arguments arguments)
    {
        Long id = arguments.integer("id");

        if(id == null)
        {
            throw ApiException.invalid("id", "is required");
        }

        return mRecords.getCall(id);
    }

    private Object searchEvents(Principal principal, Arguments arguments)
    {
        int limit = arguments.limit(DEFAULT_LIMIT, MAX_LIMIT);
        int offset = RecordsController.getOffset(arguments.cursor());
        return mRecords.searchEvents(arguments.times(arguments.parameters(Map.of())), offset, limit);
    }

    private Object listAliases(Principal principal, Arguments arguments)
    {
        if(mPlaylist == null)
        {
            throw ApiException.unavailable("The playlist isn't available");
        }

        int limit = arguments.limit(DEFAULT_LIMIT, MAX_LIMIT);
        Long cursor = arguments.cursor();
        String list = arguments.text("alias_list");
        List<Versioned<AliasConfig>> rows = mPlaylist.listAliases(list, cursor != null ? cursor : 0, limit);
        Map<String,Object> result = new LinkedHashMap<>();

        if(list == null && cursor == null)
        {
            List<Map<String,Object>> lists = new ArrayList<>();
            mPlaylist.getAliasLists().forEach((name, count) -> lists.add(Map.of("name", name, "aliasCount", count)));
            result.put("aliasLists", lists);
        }

        Page<AliasConfig> page = Page.of(rows, limit, alias -> String.valueOf(alias.value().id()), Versioned::value);
        result.put("items", page.items());
        result.put("nextCursor", page.nextCursor());
        return result;
    }

    //------------------------------------------------------------------------------------------------------------------
    // Tool plumbing
    //------------------------------------------------------------------------------------------------------------------

    private void add(String name, String title, String description, Map<String,Object> inputSchema,
                     Set<Permission> permissions, Tool tool)
    {
        mPermissions.put(name, permissions);
        McpSchema.Tool definition = McpSchema.Tool.builder(name, inputSchema)
            .title(title)
            .description(description)
            .annotations(new McpSchema.ToolAnnotations(title, true, false, true, false, null))
            .build();
        mSpecifications.add(new SyncToolSpecification(definition, (context, request) ->
            call(name, tool, context, request.arguments())));
    }

    /**
     * Runs a tool for the caller and converts the result or the error to a tool result.
     */
    CallToolResult call(String name, Tool tool, McpTransportContext context, Map<String,Object> arguments)
    {
        Principal principal = McpEndpoint.principal(context);

        if(!isVisible(principal, name))
        {
            return error("Forbidden: the API token doesn't have the permissions this tool needs (" +
                String.join(", ", mPermissions.getOrDefault(name, Set.of()).stream().map(Permission::getKey)
                    .toList()) + ")");
        }

        try
        {
            JsonNode result = mMapper.valueToTree(tool.run(principal, new Arguments(arguments, mClock)));
            markUntrusted(result);
            return CallToolResult.builder().addTextContent(mMapper.writeValueAsString(result)).isError(false).build();
        }
        catch(ApiException e)
        {
            StringBuilder message = new StringBuilder(e.getTitle());

            if(e.getDetail() != null)
            {
                message.append(": ").append(e.getDetail());
            }

            for(ApiException.FieldError error: e.getErrors())
            {
                message.append("\n").append(Arguments.toArgumentName(error.field())).append(" ")
                    .append(error.message());
            }

            return error(message.toString());
        }
        catch(Exception e)
        {
            LOGGER.error("MCP tool " + name + " failed", e);
            return error("Server error: the tool failed.  See the sdrtrunk application log.");
        }
    }

    private static CallToolResult error(String message)
    {
        return CallToolResult.builder().addTextContent(message).isError(true).build();
    }

    /**
     * Moves the fields decoded from radio transmissions under an 'untrusted' key in every object of the tree.
     */
    static void markUntrusted(JsonNode node)
    {
        if(node instanceof ObjectNode object)
        {
            ObjectNode untrusted = null;

            for(String field: UNTRUSTED_FIELDS)
            {
                JsonNode value = object.get(field);

                if(value != null)
                {
                    object.remove(field);

                    if(!value.isNull() && !(value.isTextual() && value.asText().isEmpty()))
                    {
                        if(untrusted == null)
                        {
                            untrusted = object.objectNode();
                        }

                        untrusted.set(field, value);
                    }
                }
            }

            Iterator<JsonNode> children = object.elements();

            while(children.hasNext())
            {
                markUntrusted(children.next());
            }

            if(untrusted != null)
            {
                object.set(UNTRUSTED, untrusted);
            }
        }
        else if(node instanceof ArrayNode array)
        {
            array.forEach(McpTools::markUntrusted);
        }
    }

    /**
     * Runs a tool for a caller who has its permissions
     */
    @FunctionalInterface
    interface Tool
    {
        Object run(Principal principal, Arguments arguments) throws Exception;
    }

    /**
     * Section of a result that may fail without failing the whole result
     */
    private Object optional(java.util.function.Supplier<Object> section)
    {
        try
        {
            return section.get();
        }
        catch(ApiException e)
        {
            return Map.of("unavailable", e.getDetail() != null ? e.getDetail() : e.getTitle());
        }
    }

    //------------------------------------------------------------------------------------------------------------------
    // Input schemas
    //------------------------------------------------------------------------------------------------------------------

    @SafeVarargs
    private static Map<String,Object> schema(Map.Entry<String,Object>... properties)
    {
        return schema(List.of(), properties);
    }

    @SafeVarargs
    private static Map<String,Object> schema(List<String> required, Map.Entry<String,Object>... properties)
    {
        Map<String,Object> map = new LinkedHashMap<>();

        for(Map.Entry<String,Object> property: properties)
        {
            map.put(property.getKey(), property.getValue());
        }

        Map<String,Object> schema = new LinkedHashMap<>();
        schema.put("type", "object");
        schema.put("properties", map);

        if(!required.isEmpty())
        {
            schema.put("required", required);
        }

        schema.put("additionalProperties", false);
        return schema;
    }

    private static Map.Entry<String,Object> property(String name, String type, String description)
    {
        return Map.entry(name, Map.of("type", type, "description", description));
    }

    private static Map.Entry<String,Object> enumProperty(String name, String description, List<String> values)
    {
        return Map.entry(name, Map.of("type", "string", "description", description, "enum", values));
    }

    private static Map.Entry<String,Object> limitProperty(int defaultLimit, int maxLimit)
    {
        return Map.entry("limit", Map.of("type", "integer", "minimum", 1, "maximum", maxLimit,
            "description", "Page size, default " + defaultLimit));
    }

    private static Map.Entry<String,Object> cursorProperty()
    {
        return property("cursor", "string", "nextCursor from the previous page");
    }

    private static List<String> names(Enum<?>[] values)
    {
        return Arrays.stream(values).map(Enum::name).toList();
    }

    /**
     * Tool arguments, read as the web API reads query parameters.
     */
    static class Arguments
    {
        private static final Map<String,String> ARGUMENT_NAMES = Map.of("toValue", "to_value", "talkerAlias",
            "talker_alias", "autoStart", "auto_start");
        private final Map<String,Object> mArguments;
        private final LongSupplier mClock;

        Arguments(Map<String,Object> arguments, LongSupplier clock)
        {
            mArguments = arguments != null ? arguments : Map.of();
            mClock = clock;
        }

        /**
         * Argument name for a web API parameter name, for error messages
         */
        static String toArgumentName(String parameter)
        {
            return ARGUMENT_NAMES.getOrDefault(parameter, parameter);
        }

        /**
         * Text of an argument, or null when absent or blank
         */
        String text(String name)
        {
            Object value = mArguments.get(name);

            if(value == null)
            {
                return null;
            }

            String text = value instanceof Number number && number.doubleValue() == Math.rint(number.doubleValue()) ?
                String.valueOf(number.longValue()) : String.valueOf(value);
            return text.isBlank() ? null : text.trim();
        }

        boolean flag(String name)
        {
            return Boolean.parseBoolean(text(name));
        }

        Long integer(String name)
        {
            String text = text(name);

            if(text == null)
            {
                return null;
            }

            try
            {
                return Long.parseLong(text);
            }
            catch(NumberFormatException nfe)
            {
                throw ApiException.invalid(name, "must be an integer");
            }
        }

        int limit(int defaultLimit, int maxLimit)
        {
            Long limit = integer("limit");

            if(limit == null)
            {
                return defaultLimit;
            }

            if(limit < 1 || limit > maxLimit)
            {
                throw ApiException.invalid("limit", "must be from 1 to " + maxLimit);
            }

            return limit.intValue();
        }

        Long cursor()
        {
            String cursor = text("cursor");

            if(cursor == null)
            {
                return null;
            }

            try
            {
                return Long.parseLong(cursor);
            }
            catch(NumberFormatException nfe)
            {
                throw ApiException.invalid("cursor", "isn't a cursor from this list");
            }
        }

        /**
         * Web API parameters from the arguments: snake_case names in renames are read under their API names,
         * the rest under the same name.
         */
        Function<String,String> parameters(Map<String,String> renames)
        {
            Map<String,String> parameters = new LinkedHashMap<>();

            for(String name: mArguments.keySet())
            {
                if(!name.equals("limit") && !name.equals("cursor"))
                {
                    parameters.put(renames.getOrDefault(name, name), text(name));
                }
            }

            return parameters::get;
        }

        /**
         * Converts relative since and until values (2h, 30m, 7d) to epoch milliseconds.
         */
        Function<String,String> times(Function<String,String> parameters)
        {
            return name -> {
                String value = parameters.apply(name);
                return (name.equals("since") || name.equals("until")) && value != null ? absolute(name, value) :
                    value;
            };
        }

        private String absolute(String name, String value)
        {
            Matcher matcher = DURATION.matcher(value.toLowerCase(Locale.ROOT));

            if(!matcher.matches())
            {
                return value;
            }

            long amount = Long.parseLong(matcher.group(1));
            long unit = switch(matcher.group(2))
            {
                case "s" -> 1000L;
                case "m" -> 60_000L;
                case "h" -> 3_600_000L;
                case "d" -> 86_400_000L;
                default -> 604_800_000L;
            };

            return String.valueOf(mClock.getAsLong() - amount * unit);
        }
    }
}
