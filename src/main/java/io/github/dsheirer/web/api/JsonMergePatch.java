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
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.javalin.http.Context;
import java.util.Iterator;
import java.util.Locale;
import java.util.Map;

/**
 * JSON merge patch (RFC 7386) for PATCH requests.  The patch is an object with only the fields to change: a field
 * with a value replaces it (objects merge field by field), a field set to null removes it, and arrays are replaced
 * whole.
 *
 * One addition: a nested object whose "type" differs from the current one replaces the current object instead of
 * merging with it, so {"decode": {"type": "decodeConfigP25Phase1"}} switches the decoder and takes that decoder's
 * defaults for the fields it leaves out, rather than mixing in the old decoder's fields.
 */
public final class JsonMergePatch
{
    public static final String MEDIA_TYPE = "application/merge-patch+json";
    private static final ObjectMapper MAPPER = new ObjectMapper().disable(SerializationFeature.FAIL_ON_EMPTY_BEANS);

    private JsonMergePatch()
    {
    }

    /**
     * The request body as a merge patch.
     * @throws ApiException 415 for another media type, 400 when the body isn't a JSON object
     */
    public static ObjectNode body(Context ctx)
    {
        String contentType = ctx.contentType() == null ? "" : ctx.contentType().toLowerCase(Locale.ROOT);

        if(!contentType.startsWith(MEDIA_TYPE) && !contentType.startsWith("application/json"))
        {
            throw new ApiException(415, "Unsupported media type", "The request body must be " + MEDIA_TYPE +
                " or application/json");
        }

        JsonNode patch;

        try
        {
            patch = MAPPER.readTree(ctx.bodyInputStream());
        }
        catch(Exception e)
        {
            throw ApiException.badRequest("The request body isn't valid JSON");
        }

        if(patch == null || !patch.isObject())
        {
            throw ApiException.badRequest("The request body must be a JSON object with the fields to change");
        }

        return (ObjectNode)patch;
    }

    /**
     * Applies the patch to a copy of the target.
     * @param target current representation
     * @param patch to apply
     * @return patched copy
     */
    public static JsonNode apply(JsonNode target, JsonNode patch)
    {
        if(patch == null || !patch.isObject())
        {
            return patch == null ? null : patch.deepCopy();
        }

        ObjectNode result;

        if(target != null && target.isObject() && sameType(target, patch))
        {
            result = target.deepCopy();
        }
        else
        {
            result = MAPPER.createObjectNode();
        }

        Iterator<Map.Entry<String,JsonNode>> fields = patch.fields();

        while(fields.hasNext())
        {
            Map.Entry<String,JsonNode> field = fields.next();

            if(field.getValue().isNull())
            {
                result.remove(field.getKey());
            }
            else
            {
                result.set(field.getKey(), apply(result.get(field.getKey()), field.getValue()));
            }
        }

        return result;
    }

    /**
     * Applies the patch to the representation and reads the result as the representation's class.
     * @throws ApiException 400 when the patched representation isn't valid
     */
    @SuppressWarnings("unchecked")
    public static <T> T apply(T representation, JsonNode patch)
    {
        JsonNode patched = apply(MAPPER.valueToTree(representation), patch);

        try
        {
            return (T)MAPPER.treeToValue(patched, representation.getClass());
        }
        catch(Exception e)
        {
            throw ApiException.badRequest(ApiSupport.describeJsonError(e));
        }
    }

    /**
     * Indicates if the patch object keeps the target's type: it has no "type" field, or the same one.
     */
    private static boolean sameType(JsonNode target, JsonNode patch)
    {
        JsonNode patchType = patch.get("type");
        return patchType == null || patchType.isNull() || patchType.equals(target.get("type"));
    }
}
