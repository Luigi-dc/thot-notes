package app.thot.core.sync.radio;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.Closeable;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * {@link NearbyRadio} on systems without BlueZ's and NetworkManager's command-line
 * tools, such as the Flatpak sandbox: a small Python process (radio_helper.py)
 * talks to them over D-Bus. Python and its GLib bindings ship with the runtime.
 */
public final class HelperRadio implements NearbyRadio {

    private Process process;
    private BufferedWriter requests;
    private BufferedReader replies;

    private HelperRadio() {}

    /** A radio when the helper runs and finds Bluetooth and Wi-Fi, else null. */
    public static NearbyRadio createIfAvailable() {
        HelperRadio radio = new HelperRadio();
        try {
            JsonObject reply = radio.ask(new JsonObject(), "check");
            return reply.get("radio").getAsBoolean() ? radio : null;
        } catch (IOException | RuntimeException e) {
            radio.stop();
            return null;
        }
    }

    private synchronized JsonObject ask(JsonObject request, String op) throws IOException {
        request.addProperty("op", op);
        try {
            if (process == null || !process.isAlive()) start();
            requests.write(request.toString());
            requests.newLine();
            requests.flush();
            String line = replies.readLine();
            if (line == null) throw new IOException("The radio helper stopped");
            JsonObject reply = JsonParser.parseString(line).getAsJsonObject();
            if (reply.has("error")) throw new IOException(reply.get("error").getAsString());
            return reply;
        } catch (IOException e) {
            if (process != null && !process.isAlive()) stop();
            throw e;
        }
    }

    private void start() throws IOException {
        String script;
        try (InputStream in = HelperRadio.class.getResourceAsStream("radio_helper.py")) {
            if (in == null) throw new IOException("radio_helper.py is missing");
            script = new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
        process = new ProcessBuilder("python3", "-I", "-u", "-c", script)
                .redirectError(ProcessBuilder.Redirect.DISCARD).start();
        requests = new BufferedWriter(new OutputStreamWriter(process.getOutputStream(), StandardCharsets.UTF_8));
        replies = new BufferedReader(new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8));
    }

    private synchronized void stop() {
        if (process != null) process.destroy();
        process = null;
    }

    @Override
    public List<Link> scan(long timeoutMs) throws IOException {
        JsonObject request = new JsonObject();
        request.addProperty("service", RadioProtocol.SERVICE);
        request.addProperty("timeoutMs", timeoutMs);
        List<Link> links = new ArrayList<>();
        for (JsonElement device : ask(request, "scan").getAsJsonArray("devices")) {
            try {
                links.add(connect(device.getAsString()));
            } catch (IOException e) {
                // A stale address or a device gone out of range; the next pass retries.
            }
        }
        return links;
    }

    private Link connect(String device) throws IOException {
        JsonObject request = new JsonObject();
        request.addProperty("device", device);
        JsonObject found = ask(request, "connect").getAsJsonObject("characteristics");
        Map<String, String> characteristics = new TreeMap<>();
        for (Map.Entry<String, JsonElement> entry : found.entrySet()) {
            characteristics.put(entry.getKey(), entry.getValue().getAsString());
        }
        return new HelperLink(device, characteristics);
    }

    private final class HelperLink implements Link {
        private final String device;
        private final Map<String, String> characteristics;

        HelperLink(String device, Map<String, String> characteristics) {
            this.device = device;
            this.characteristics = characteristics;
        }

        private JsonObject at(String characteristic) throws IOException {
            String path = characteristics.get(characteristic);
            if (path == null) throw new IOException("Missing characteristic");
            JsonObject request = new JsonObject();
            request.addProperty("path", path);
            return request;
        }

        @Override
        public byte[] read(String characteristic) throws IOException {
            JsonArray data = ask(at(characteristic), "read").getAsJsonArray("value");
            byte[] value = new byte[data.size()];
            for (int i = 0; i < value.length; i++) value[i] = (byte) data.get(i).getAsInt();
            return value;
        }

        @Override
        public void write(String characteristic, byte[] value) throws IOException {
            JsonObject request = at(characteristic);
            JsonArray data = new JsonArray();
            for (byte b : value) data.add(b & 0xFF);
            request.add("value", data);
            ask(request, "write");
        }

        @Override
        public void close() {
            JsonObject request = new JsonObject();
            request.addProperty("device", device);
            try {
                ask(request, "disconnect");
            } catch (IOException ignored) {
                // Already gone.
            }
        }
    }

    @Override
    public Closeable joinNetwork(String ssid, String password) throws IOException {
        JsonObject request = new JsonObject();
        request.addProperty("ssid", ssid);
        request.addProperty("password", password);
        JsonObject joined = ask(request, "join");
        return () -> ask(joined, "leave");
    }
}
