package local.deskbuddies;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.Charset;
import java.security.MessageDigest;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/** Small bounded HTTP/1.1 receiver; one request per connection, no persistent client sockets. */
public final class EventServer {
    private static final Charset UTF8 = Charset.forName("UTF-8");
    private static final Charset ASCII = Charset.forName("US-ASCII");
    private final AppState app;
    private volatile boolean running;
    private volatile ServerSocket server;
    private final ThreadPoolExecutor workers = new ThreadPoolExecutor(2, 2, 0, TimeUnit.SECONDS,
        new ArrayBlockingQueue<Runnable>(8));
    public EventServer(AppState app) { this.app = app; }

    public void start() {
        running = true;
        new Thread(() -> {
            try (ServerSocket listener = new ServerSocket()) {
                server = listener;
                listener.setReuseAddress(true);
                listener.bind(new InetSocketAddress(AppState.PORT), 8);
                app.listening = true;
                app.serverStatus = "接收服务已就绪";
                while (running) {
                    Socket socket = listener.accept();
                    try { workers.execute(() -> handle(socket)); }
                    catch (java.util.concurrent.RejectedExecutionException busy) { socket.close(); }
                }
            } catch (IOException e) {
                if (running) app.serverStatus = "接收失败，请重新打开应用";
            } finally { app.listening = false; }
        }, "buddy-listener").start();
    }

    public void close() {
        running = false;
        try { if (server != null) server.close(); } catch (IOException ignored) { }
        workers.shutdownNow();
        app.listening = false;
    }

    private static final class BadRequest extends Exception {
        final int code;
        BadRequest(int code, String message) { super(message); this.code = code; }
    }

    private String line(InputStream input, int max) throws IOException, BadRequest {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        while (out.size() <= max) {
            int b = input.read();
            if (b == -1) throw new BadRequest(400, "Incomplete request");
            if (b == '\n') return new String(out.toByteArray(), ASCII).replace("\r", "");
            out.write(b);
        }
        throw new BadRequest(413, "Header too large");
    }

    private void handle(Socket socket) {
        try (Socket s = socket) {
            s.setSoTimeout(3500);
            try {
                InputStream input = s.getInputStream();
                String[] request = line(input, 2048).split(" ");
                if (request.length != 3 || !request[2].startsWith("HTTP/1.")) throw new BadRequest(400, "Invalid HTTP request");
                Map<String, String> headers = new HashMap<>();
                int total = 0;
                while (true) {
                    String h = line(input, 2048);
                    if (h.isEmpty()) break;
                    total += h.length();
                    if (total > 8192) throw new BadRequest(413, "Headers too large");
                    int colon = h.indexOf(':');
                    if (colon < 1) throw new BadRequest(400, "Invalid header");
                    String key = h.substring(0, colon).trim().toLowerCase(Locale.US);
                    if (headers.containsKey(key)) throw new BadRequest(400, "Duplicate header");
                    headers.put(key, h.substring(colon + 1).trim());
                }
                // Native AI clients do not need browser Origin access. No CORS or website control.
                if (headers.containsKey("origin")) throw new BadRequest(403, "Browser origins are not supported");
                if (headers.containsKey("transfer-encoding")) throw new BadRequest(400, "Chunked requests are not supported");
                String path = request[1], method = request[0];
                if (path.equals("/health") && method.equals("GET")) {
                    respond(s, 200, new JSONObject().put("ok", true).put("name", "Desk Buddies").put("version", "0.2.1").toString());
                    return;
                }
                String auth = headers.get("authorization");
                if (auth == null || !MessageDigest.isEqual(auth.getBytes(UTF8),
                    ("Bearer " + app.token).getBytes(UTF8))) throw new BadRequest(401, "Bearer token required");
                app.pruneExpired();
                if (path.equals("/v1/agents") && method.equals("GET")) {
                    respond(s, 200, new JSONObject().put("agents", app.agents()).toString()); return;
                }
                if (!(path.equals("/v1/events") || path.equals("/v1/remove") || path.equals("/mcp")))
                    throw new BadRequest(404, "Unknown endpoint");
                if (!method.equals("POST")) throw new BadRequest(405, "Use POST");
                String contentType = headers.get("content-type");
                if (contentType == null || !contentType.toLowerCase(Locale.US).split(";", 2)[0].trim().equals("application/json"))
                    throw new BadRequest(415, "Content-Type must be application/json");
                int length;
                try { length = Integer.parseInt(headers.get("content-length")); }
                catch (Exception e) { throw new BadRequest(411, "Content-Length required"); }
                if (length < 1 || length > 16384) throw new BadRequest(413, "Body must be 1-16384 bytes");
                byte[] body = new byte[length];
                int offset = 0;
                while (offset < length) {
                    int count = input.read(body, offset, length - offset);
                    if (count < 0) throw new BadRequest(400, "Incomplete body");
                    offset += count;
                }
                JSONObject json;
                try { json = new JSONObject(new String(body, UTF8)); }
                catch (JSONException e) { throw new BadRequest(400, "Expected a JSON object"); }
                if (path.equals("/mcp")) {
                    JSONObject result = rpc(json);
                    respond(s, result == null ? 202 : 200, result == null ? "" : result.toString());
                } else if (path.equals("/v1/remove")) {
                    app.remove(json.getString("agent_id"));
                    respond(s, 200, "{\"ok\":true}");
                } else respond(s, 200, app.publish(json).toString());
            } catch (BadRequest e) { respond(s, e.code, new JSONObject().put("error", e.getMessage()).toString()); }
            catch (IllegalArgumentException | JSONException e) {
                respond(s, 400, new JSONObject().put("error", e.getMessage()).toString());
            }
        } catch (Exception ignored) { /* A disconnected or timed-out client must not stop the receiver. */ }
    }

    private void respond(Socket s, int code, String body) throws IOException {
        byte[] bytes = body.getBytes(UTF8);
        String reason = code == 200 ? "OK" : code == 202 ? "Accepted" : "Error";
        String header = "HTTP/1.1 " + code + " " + reason + "\r\nContent-Type: application/json; charset=utf-8\r\n"
            + "Cache-Control: no-store\r\nConnection: close\r\nContent-Length: " + bytes.length + "\r\n\r\n";
        OutputStream out = s.getOutputStream();
        out.write(header.getBytes(ASCII)); out.write(bytes); out.flush();
        if (code >= 400) {
            // An early rejection can leave a request body unread. Closing immediately may
            // reset the TCP connection and discard the JSON error already written above.
            s.shutdownOutput();
            s.setSoTimeout(300);
            try {
                InputStream in = s.getInputStream();
                byte[] discard = new byte[2048];
                int budget = 65536;
                while (budget > 0) {
                    int count = in.read(discard, 0, Math.min(discard.length, budget));
                    if (count < 0) break;
                    budget -= count;
                }
            } catch (IOException ignored) { /* Bounded drain; the error response has been sent. */ }
        }
    }

    private JSONObject rpc(JSONObject request) throws JSONException {
        Object id = request.opt("id");
        String method = request.optString("method", "");
        if (!"2.0".equals(request.optString("jsonrpc")) || method.isEmpty()) return rpcError(id, -32600, "Invalid Request");
        if (!request.has("id")) return null;
        JSONObject result;
        switch (method) {
            case "initialize":
                String version = request.optJSONObject("params") == null ? "" : request.getJSONObject("params").optString("protocolVersion");
                if (!version.equals("2025-03-26") && !version.equals("2025-06-18")) version = "2025-06-18";
                result = new JSONObject().put("protocolVersion", version)
                    .put("capabilities", new JSONObject().put("tools", new JSONObject()))
                    .put("serverInfo", new JSONObject().put("name", "desk-buddies").put("version", "0.2.1"))
                    .put("instructions", "Use publish_state to show your task and expression on the Android desktop companion. "
                        + "Choose a unique agent_id for each AI chat. Set environment_id and environment_name so chats from one computer/runtime are grouped together; use the same environment_id for all chats in that environment. "
                        + "Use name as the chat's display name. Users can rename the environment in the phone app. Publish working, waiting, done or error as appropriate. "
                        + "Records show offline after at least 24 hours without updates and are removed after 15 days. Expressions are presentation signals.");
                break;
            case "ping": result = new JSONObject(); break;
            case "tools/list": result = new JSONObject().put("tools", toolList()); break;
            case "tools/call":
                try {
                    JSONObject params = request.getJSONObject("params");
                    String name = params.getString("name");
                    JSONObject args = params.optJSONObject("arguments");
                    if (args == null) args = new JSONObject();
                    JSONObject value;
                    if (name.equals("publish_state")) value = app.publish(args);
                    else if (name.equals("list_companions")) value = new JSONObject().put("agents", app.agents());
                    else if (name.equals("remove_companion")) {
                        app.remove(args.getString("agent_id")); value = new JSONObject().put("ok", true);
                    } else return rpcError(id, -32602, "Unknown tool");
                    result = toolResult(value.toString(), false);
                } catch (IllegalArgumentException | JSONException e) { result = toolResult(e.getMessage(), true); }
                break;
            default: return rpcError(id, -32601, "Method not found");
        }
        return new JSONObject().put("jsonrpc", "2.0").put("id", id == null ? JSONObject.NULL : id).put("result", result);
    }

    private JSONObject rpcError(Object id, int code, String message) throws JSONException {
        return new JSONObject().put("jsonrpc", "2.0").put("id", id == null ? JSONObject.NULL : id)
            .put("error", new JSONObject().put("code", code).put("message", message));
    }
    private JSONObject toolResult(String text, boolean error) throws JSONException {
        return new JSONObject().put("isError", error).put("content", new JSONArray()
            .put(new JSONObject().put("type", "text").put("text", text)));
    }
    private JSONObject property(String description) throws JSONException {
        return new JSONObject().put("type", "string").put("description", description);
    }
    private JSONArray toolList() throws JSONException {
        JSONObject props = new JSONObject()
            .put("agent_id", property("Unique stable ID per AI/session, 1-64 letters, digits, _ . : -").put("pattern", "^[A-Za-z0-9_.:-]{1,64}$"))
            .put("environment_id", property("Stable ID shared by all chats from the same computer/runtime; at most 64 characters").put("pattern", "^[A-Za-z0-9_.:-]{1,64}$"))
            .put("environment_name", property("Suggested display name for the computer/runtime; users can rename it in the app; at most 48 characters").put("maxLength", 48))
            .put("name", property("Chat/session display name; at most 48 characters").put("maxLength", 48))
            .put("state", property("Task state").put("enum", jsonStrings(AgentStore.STATES)))
            .put("emotion", property("Expression to display").put("enum", jsonStrings(AgentStore.EMOTIONS)))
            .put("task", property("Short task title").put("maxLength", 120))
            .put("message", property("Short message to the user").put("maxLength", 600))
            .put("event_kind", property("state (default), or activity which cannot clear a pending waiting state").put("enum", jsonStrings(new String[]{"state", "activity"})))
            .put("task_id", property("Optional task identifier").put("maxLength", 100))
            .put("event_id", property("Optional unique event ID for retry deduplication").put("maxLength", 100))
            .put("lease_seconds", new JSONObject().put("type", "integer").put("minimum", 30).put("maximum", 86400).put("default", 86400));
        JSONObject schema = new JSONObject().put("type", "object").put("properties", props)
            .put("required", new JSONArray().put("agent_id").put("state"));
        return new JSONArray()
            .put(new JSONObject().put("name", "publish_state").put("description", "Update your Android desktop companion's task, message and expression.").put("inputSchema", schema))
            .put(new JSONObject().put("name", "list_companions").put("description", "List all AI companions and their states.")
                .put("inputSchema", new JSONObject().put("type", "object").put("properties", new JSONObject())))
            .put(new JSONObject().put("name", "remove_companion").put("description", "Remove your obsolete companion/session from the screen.")
                .put("inputSchema", new JSONObject().put("type", "object").put("properties", new JSONObject().put("agent_id", property("Companion ID")))
                    .put("required", new JSONArray().put("agent_id"))));
    }

    private static JSONArray jsonStrings(String[] values) {
        JSONArray result = new JSONArray();
        for (String value : values) result.put(value);
        return result;
    }
}
