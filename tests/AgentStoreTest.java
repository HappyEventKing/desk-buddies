package local.deskbuddies;

public final class AgentStoreTest {
    private static int assertions;
    private static AgentStore.Agent a(String id, String state, long time, long lease) {
        return new AgentStore.Agent(id, id, state, "neutral", "Task", "Message", "t1", time, lease);
    }
    private static void check(boolean ok, String message) {
        assertions++;
        if (!ok) throw new AssertionError(message);
    }
    private static void rejects(Runnable r) {
        try { r.run(); throw new AssertionError("Expected validation failure"); }
        catch (IllegalArgumentException expected) { assertions++; }
    }
    public static void main(String[] args) {
        AgentStore s = new AgentStore(); long now = 10000000000L;
        check(s.focus(now) == null, "Empty store");
        s.update(a("codex", "working", now, 30000), "start");
        s.update(a("hermes", "waiting", now - 10, 30000), "start");
        s.update(a("research", "done", now + 5, 30000), "start");
        check(s.snapshot().size() == 3, "Independent agents");
        check(s.focus(now).id.equals("hermes"), "Waiting outranks newer working/done");
        check(!s.update(a("hermes", "working", now + 20, 30000), "start"), "Retry is ignored");
        check(s.get("hermes").state.equals("waiting"), "Retry cannot overwrite state");
        s.update(a("hermes", "idle", now + 20, 30000), "idle");
        check(s.focus(now + 20).id.equals("codex"), "Working outranks done/idle");
        s.update(a("research", "error", now + 30, 30000), "error");
        check(s.focus(now + 30).id.equals("research"), "Error outranks working");
        check(s.get("codex").effectiveState(now + AgentStore.OFFLINE_MILLIS - 1).equals("working"), "Lease valid before boundary");
        check(s.get("codex").effectiveState(now + AgentStore.OFFLINE_MILLIS).equals("offline"), "Lease expires at boundary");
        s.update(a("fresh", "idle", now + AgentStore.OFFLINE_MILLIS + 31, 30000), "");
        check(s.focus(now + AgentStore.OFFLINE_MILLIS + 32).id.equals("fresh"), "Online idle outranks offline waiting/error");
        s.snapshot().clear(); check(s.snapshot().size() == 4, "Snapshot is defensive");
        rejects(() -> s.update(a("bad id", "idle", now, 30000), ""));
        rejects(() -> s.update(a("ok", "unknown", now, 30000), ""));
        rejects(() -> s.update(a("ok", "idle", now, 29999), ""));
        rejects(() -> s.update(a("ok", "idle", now, 86400001), ""));
        AgentStore full = new AgentStore();
        for (int i = 0; i < AgentStore.MAX_AGENTS; i++) full.update(a("ai" + i, "idle", now + i, 30000), "");
        check(full.update(a("overflow", "idle", now + 500, 30000), ""), "New agent accepted at capacity");
        check(full.get("ai0") == null && full.get("ai1") != null && full.snapshot().size() == 300, "Oldest agent evicted");
        check(full.update(a("ai2", "done", now + 501, 30000), ""), "Existing agents update at capacity");
        full.remove("ai1"); check(full.update(a("new", "idle", now, 30000), ""), "Removed slots can be reused");
        AgentStore expiry = new AgentStore();
        expiry.update(a("old", "waiting", now, 30000), "event");
        expiry.update(a("newer", "working", now + 1, 30000), "");
        check(!expiry.prune(now + AgentStore.RETENTION_MILLIS - 1), "Retention before boundary");
        check(expiry.prune(now + AgentStore.RETENTION_MILLIS), "Retention boundary prunes");
        check(expiry.get("old") == null && expiry.get("newer") != null, "Only expired record removed");
        check(expiry.update(a("old", "working", now + AgentStore.RETENTION_MILLIS, 30000), "event"), "Removed session can return");
        System.out.println("AgentStore: " + assertions + " assertions passed");
    }
}
