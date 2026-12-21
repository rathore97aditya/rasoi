package app.rasoi.core;

import org.json.JSONException;
import org.json.JSONObject;

/**
 * One syncable record. Think of it as a row with an id, a version (updatedAt) and a
 * soft-delete flag. Deletes are kept as "tombstones" so the other phone learns about them.
 */
public final class Rec {
    public final String id;
    public final String type;
    public final long updatedAt;
    public final boolean deleted;
    public final JSONObject data;

    public Rec(String id, String type, long updatedAt, boolean deleted, JSONObject data) {
        this.id = id;
        this.type = type;
        this.updatedAt = updatedAt;
        this.deleted = deleted;
        this.data = data == null ? new JSONObject() : data;
    }

    JSONObject toJson() throws JSONException {
        JSONObject o = new JSONObject();
        o.put("id", id);
        o.put("type", type);
        o.put("updatedAt", updatedAt);
        o.put("deleted", deleted);
        o.put("data", data);
        return o;
    }

    static Rec fromJson(JSONObject o) throws JSONException {
        return new Rec(o.getString("id"), o.getString("type"), o.getLong("updatedAt"),
                o.optBoolean("deleted", false), o.optJSONObject("data"));
    }
}
