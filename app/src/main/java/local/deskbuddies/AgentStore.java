package local.deskbuddies;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Android-independent state machine. All mutating and snapshot operations are synchronized. */
public final class AgentStore {
    public static final int MAX_AGENTS = 300;
    public static final long OFFLINE_MILLIS = 24L * 60 * 60 * 1000;
    public static final long RETENTION_MILLIS = 15L * OFFLINE_MILLIS;
    private final Map<String, Agent> agents = new LinkedHashMap<>();
    private final Map<String, Boolean> recentEvents = new LinkedHashMap<>();
    public static final String[] STATES = {"idle", "working", "waiting", "done", "error", "interrupted", "ended", "offline"};
    public static final String[] EMOTIONS = {"neutral", "focused", "curious", "happy", "confused", "sleepy"};

    public static final class Agent {
        public final String id, environmentId, environmentName, name, state, emotion, task, message, taskId;
        public final long updatedAt, leaseMillis;
        public Agent(String id, String name, String state, String emotion, String task,
                     String message, String taskId, long updatedAt, long leaseMillis) {
            this(id, id, name, name, state, emotion, task, message, taskId, updatedAt, leaseMillis);
        }
        public Agent(String id, String environmentId, String environmentName, String name,
                     String state, String emotion, String task, String message, String taskId,
                     long updatedAt, long leaseMillis) {
            this.id = id; this.environmentId = environmentId; this.environmentName = environmentName;
            this.name = name; this.state = state; this.emotion = emotion;
            this.task = task; this.message = message; this.taskId = taskId;
            this.updatedAt = updatedAt; this.leaseMillis = leaseMillis;
        }
        public String effectiveState(long now) {
            return now - updatedAt >= Math.max(OFFLINE_MILLIS, leaseMillis) ? "offline" : state;
        }
    }

    public static boolean contains(String[] values, String v) {
        for (String value : values) if (value.equals(v)) return true;
        return false;
    }

    public synchronized boolean update(Agent agent, String eventId) {
        if (agent.id == null || !agent.id.matches("[A-Za-z0-9_.:-]{1,64}"))
            throw new IllegalArgumentException("agent_id must be 1-64 letters, digits or _ . : -");
        if (!contains(STATES, agent.state)) throw new IllegalArgumentException("Unknown state");
        if (!contains(EMOTIONS, agent.emotion)) throw new IllegalArgumentException("Unknown emotion");
        if (agent.name == null || agent.name.trim().isEmpty() || agent.name.length() > 48)
            throw new IllegalArgumentException("name must have 1-48 characters");
        if (agent.environmentId == null || !agent.environmentId.matches("[A-Za-z0-9_.:-]{1,64}"))
            throw new IllegalArgumentException("environment_id must be 1-64 letters, digits or _ . : -");
        if (agent.environmentName == null || agent.environmentName.trim().isEmpty() || agent.environmentName.length() > 48)
            throw new IllegalArgumentException("environment_name must have 1-48 characters");
        if (agent.task.length() > 120 || agent.message.length() > 600 || agent.taskId.length() > 100)
            throw new IllegalArgumentException("task/message/task_id too long");
        if (agent.leaseMillis < 30000 || agent.leaseMillis > OFFLINE_MILLIS)
            throw new IllegalArgumentException("lease_seconds must be between 30 and 86400");
        String key = agent.id + "/" + eventId;
        if (!eventId.isEmpty() && recentEvents.containsKey(key)) return false;
        if (!agents.containsKey(agent.id) && agents.size() >= MAX_AGENTS) {
            Agent oldest = null;
            for (Agent current : agents.values())
                if (oldest == null || current.updatedAt < oldest.updatedAt) oldest = current;
            if (oldest != null) remove(oldest.id);
        }
        agents.put(agent.id, agent);
        if (!eventId.isEmpty()) {
            recentEvents.put(key, true);
            if (recentEvents.size() > 256) recentEvents.remove(recentEvents.keySet().iterator().next());
        }
        return true;
    }

    public synchronized List<Agent> snapshot() { return new ArrayList<>(agents.values()); }
    public synchronized Agent get(String id) { return agents.get(id); }
    public synchronized void remove(String id) {
        agents.remove(id);
        java.util.Iterator<String> keys = recentEvents.keySet().iterator();
        while (keys.hasNext()) if (keys.next().startsWith(id + "/")) keys.remove();
    }

    public synchronized boolean prune(long now) {
        List<String> expired = new ArrayList<>();
        for (Agent agent : agents.values())
            if (now - agent.updatedAt >= RETENTION_MILLIS) expired.add(agent.id);
        for (String id : expired) remove(id);
        return !expired.isEmpty();
    }

    public synchronized Agent focus(long now) {
        List<Agent> list = snapshot();
        Collections.sort(list, new Comparator<Agent>() {
            @Override public int compare(Agent a, Agent b) {
                int p = priority(b.effectiveState(now)) - priority(a.effectiveState(now));
                return p != 0 ? p : (b.updatedAt < a.updatedAt ? -1 : b.updatedAt == a.updatedAt ? 0 : 1);
            }
        });
        return list.isEmpty() ? null : list.get(0);
    }

    private static int priority(String state) {
        switch (state) {
            case "waiting": return 5;
            case "error": return 4;
            case "working": return 3;
            case "done": return 2;
            case "interrupted": case "idle": return 1;
            default: return 0;
        }
    }
}
