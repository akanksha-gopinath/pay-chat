package com.chat.json;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class JsonCodec {

    private JsonCodec() {}

    public static JSONObject parse(String json) {
        return new JSONObject(json);
    }

    public static String getString(JSONObject obj, String key) {
        return obj.optString(key, null);
    }

    public static long getLong(JSONObject obj, String key) {
        return obj.optLong(key, 0L);
    }

    public static int getInt(JSONObject obj, String key, int defaultValue) {
        return obj.optInt(key, defaultValue);
    }

    public static List<String> getStringList(JSONObject obj, String key) {
        List<String> result = new ArrayList<>();
        JSONArray arr = obj.optJSONArray(key);
        if (arr != null) {
            for (int i = 0; i < arr.length(); i++) {
                result.add(arr.getString(i));
            }
        }
        return result;
    }

    public static String toJson(Map<String, Object> map) {
        return new JSONObject(map).toString();
    }

    public static String object(Object... keyValuePairs) {
        JSONObject obj = new JSONObject();
        for (int i = 0; i < keyValuePairs.length; i += 2) {
            obj.put((String) keyValuePairs[i], keyValuePairs[i + 1]);
        }
        return obj.toString();
    }

    public static JSONArray arrayOf(List<Map<String, Object>> items) {
        JSONArray arr = new JSONArray();
        for (Map<String, Object> item : items) {
            arr.put(new JSONObject(item));
        }
        return arr;
    }

    public static String toJsonArray(List<Map<String, Object>> items) {
        return arrayOf(items).toString();
    }

    public static Set<String> keys(JSONObject obj) {
        return obj.keySet();
    }
}
