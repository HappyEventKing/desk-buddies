package local.deskbuddies;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Base64;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import java.net.Inet4Address;
import java.net.NetworkInterface;
import java.security.SecureRandom;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

public final class AppState {
    public static final int PORT = 8765;
    private static AppState instance;
    public final AgentStore store = new AgentStore();
    private final SharedPreferences prefs;
    private final Context context;
    private final Map<String, String> environmentNameOverrides = new LinkedHashMap<>();
    public volatile String token;
    public volatile String serverStatus = "正在启动接收服务";
    public volatile boolean listening;
    public volatile long revision;

    public static synchronized AppState get(Context context) {
        if (instance == null) instance = new AppState(context.getApplicationContext());
        return instance;
    }

    private AppState(Context context) {
        this.context = context;
        prefs = context.getSharedPreferences("companion", Context.MODE_PRIVATE);
        String existing = prefs.getString("token", null);
        if (existing == null) {
            existing = newToken();
            prefs.edit().putString("token", existing).commit();
        }
        token = existing;
        try {
            JSONObject savedNames = new JSONObject(prefs.getString("environment_names", "{}"));
            java.util.Iterator<String> keys = savedNames.keys();
            while (keys.hasNext()) {
                String key = keys.next(); String value = savedNames.optString(key, "");
                if (!key.isEmpty() && !value.trim().isEmpty()) environmentNameOverrides.put(key, value);
            }
        } catch (Exception ignored) { }
        try {
            JSONArray saved = new JSONArray(prefs.getString("agents", "[]"));
            for (int i = 0; i < saved.length(); i++) {
                JSONObject a = saved.getJSONObject(i);
                String id = a.getString("agent_id"), name = a.getString("name");
                store.update(new AgentStore.Agent(id, a.optString("environment_id", id),
                    a.optString("environment_name", name), name,
                    a.getString("state"), a.getString("emotion"), a.getString("task"),
                    a.getString("message"), a.optString("task_id", ""), a.getLong("updated_at"),
                    a.getLong("lease_seconds") * 1000), "");
            }
        } catch (Exception ignored) { /* Recover valid records already loaded from a damaged snapshot. */ }
        pruneExpired();
    }

    private static String newToken() {
        byte[] random = new byte[24];
        new SecureRandom().nextBytes(random);
        return Base64.encodeToString(random, Base64.NO_WRAP | Base64.URL_SAFE | Base64.NO_PADDING);
    }

    /** Changing the token is only exposed via the local settings screen. */
    public synchronized boolean rotateToken() {
        String replacement = newToken();
        if (!prefs.edit().putString("token", replacement).commit()) return false;
        token = replacement;
        return true;
    }

    private String string(JSONObject o, String key, String fallback) {
        if (!o.has(key)) return fallback;
        Object value = o.opt(key);
        if (!(value instanceof String)) throw new IllegalArgumentException(key + " must be a string");
        return (String) value;
    }

    public synchronized String environmentName(AgentStore.Agent agent) {
        String override = environmentNameOverrides.get(agent.environmentId);
        return override == null ? agent.environmentName : override;
    }

    public synchronized boolean renameEnvironment(String environmentId, String name) {
        if (environmentId == null || environmentId.isEmpty() || name == null
                || name.trim().isEmpty() || name.trim().length() > 48) return false;
        Map<String, String> replacement = new LinkedHashMap<>(environmentNameOverrides);
        replacement.put(environmentId, name.trim());
        JSONObject saved = new JSONObject();
        try {
            for (Map.Entry<String, String> entry : replacement.entrySet())
                saved.put(entry.getKey(), entry.getValue());
        } catch (JSONException impossible) { return false; }
        if (!prefs.edit().putString("environment_names", saved.toString()).commit()) return false;
        environmentNameOverrides.clear(); environmentNameOverrides.putAll(replacement);
        revision++;
        return true;
    }

    public synchronized JSONObject publish(JSONObject input) throws JSONException {
        pruneExpired();
        String id = string(input, "agent_id", "");
        String status = string(input, "state", "");
        AgentStore.Agent old = store.get(id);
        String eventKind = string(input, "event_kind", "state");
        if (!eventKind.equals("state") && !eventKind.equals("activity"))
            throw new IllegalArgumentException("event_kind must be state or activity");
        // Background activity cannot dismiss a pending request for a human decision.
        if (eventKind.equals("activity") && old != null && status.equals("working")
                && old.effectiveState(System.currentTimeMillis()).equals("waiting"))
            return new JSONObject().put("ok", true).put("applied", false).put("reason", "waiting_for_user");
        String defaultEmotion = status.equals("working") ? "focused" : status.equals("done") ? "happy"
            : status.equals("waiting") ? "curious" : status.equals("error") ? "confused" : "neutral";
        Object leaseValue = input.opt("lease_seconds");
        if (leaseValue != null && (!(leaseValue instanceof Number)
                || ((Number) leaseValue).doubleValue() != ((Number) leaseValue).longValue()))
            throw new IllegalArgumentException("lease_seconds must be an integer");
        long lease = input.optLong("lease_seconds", 86400);
        if (lease < 30 || lease > 86400) throw new IllegalArgumentException("lease_seconds must be 30-86400");
        String eventId = string(input, "event_id", "");
        if (eventId.length() > 100) throw new IllegalArgumentException("event_id too long");
        AgentStore.Agent agent = new AgentStore.Agent(id,
            string(input, "environment_id", old == null ? id : old.environmentId),
            string(input, "environment_name", old == null ? string(input, "name", id) : old.environmentName),
            string(input, "name", old == null ? id : old.name),
            status, string(input, "emotion", defaultEmotion),
            string(input, "task", old == null ? "" : old.task),
            string(input, "message", old == null ? "" : old.message),
            string(input, "task_id", old == null ? "" : old.taskId), System.currentTimeMillis(), lease * 1000);
        boolean applied = store.update(agent, eventId);
        if (applied) {
            save();
            if (old == null || !old.state.equals(agent.state) || !old.taskId.equals(agent.taskId))
                BuddyNotifications.show(context, agent);
        }
        return new JSONObject().put("ok", true).put("applied", applied).put("agent_id", id);
    }

    public synchronized void remove(String id) { store.remove(id); save(); }

    public synchronized void pruneExpired() {
        if (store.prune(System.currentTimeMillis())) save();
    }

    private void save() {
        if (!prefs.edit().putString("agents", agents().toString()).commit())
            throw new IllegalStateException("Unable to persist agent state");
        revision++;
    }

    public JSONArray agents() {
        JSONArray result = new JSONArray();
        long now = System.currentTimeMillis();
        for (AgentStore.Agent a : store.snapshot()) {
            try {
                result.put(new JSONObject().put("agent_id", a.id).put("name", a.name)
                    .put("environment_id", a.environmentId).put("environment_name", environmentName(a))
                    .put("state", a.state).put("effective_state", a.effectiveState(now))
                    .put("emotion", a.emotion).put("task", a.task).put("message", a.message)
                    .put("task_id", a.taskId).put("updated_at", a.updatedAt)
                    .put("lease_seconds", a.leaseMillis / 1000));
            } catch (JSONException impossible) { throw new IllegalStateException(impossible); }
        }
        return result;
    }

    public static String address() {
        try {
            for (NetworkInterface ni : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!ni.isUp() || ni.isLoopback()) continue;
                for (java.net.InetAddress a : Collections.list(ni.getInetAddresses()))
                    if (a instanceof Inet4Address && !a.isLoopbackAddress() && a.isSiteLocalAddress())
                        return a.getHostAddress();
            }
        } catch (Exception ignored) { }
        return null;
    }
}
