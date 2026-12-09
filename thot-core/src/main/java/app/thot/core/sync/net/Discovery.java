package app.thot.core.sync.net;

import java.io.Closeable;
import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.InterfaceAddress;
import java.net.NetworkInterface;
import java.net.SocketException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;

/**
 * Finds the other Thot devices on the local network (home Wi-Fi or the
 * phone's hotspot) without typing any address.
 *
 * <p>Every device broadcasts a small UDP announcement every two seconds and
 * listens for the others'. The announcement only says "a Thot device with
 * this id listens on this port": who may actually connect is decided by the
 * encrypted handshake ({@link SecureChannel}).</p>
 */
public final class Discovery implements Closeable {

    public static final int PORT = 48270;
    private static final String MAGIC = "THOT1";
    private static final long INTERVAL_MS = 2000;

    /** A device heard on the network; {@code pairing} while it shows a pairing code. */
    public record Peer(String deviceId, String name, InetAddress address, int port, boolean pairing) {}

    private final String deviceId;
    private final String name;
    private final int tcpPort;
    private final Consumer<Peer> onPeer;
    private DatagramSocket socket;
    private volatile boolean running;
    private volatile boolean pairing;

    public Discovery(String deviceId, String name, int tcpPort, Consumer<Peer> onPeer) {
        this.deviceId = deviceId;
        this.name = name;
        this.tcpPort = tcpPort;
        this.onPeer = onPeer;
    }

    /** Announces (or stops announcing) that this device shows a pairing code. */
    public void setPairing(boolean pairing) {
        this.pairing = pairing;
    }

    public void start() throws IOException {
        socket = new DatagramSocket(null);
        socket.setReuseAddress(true);
        socket.setBroadcast(true);
        socket.bind(new InetSocketAddress(PORT));
        running = true;
        Thread listener = new Thread(this::listen, "thot-discovery-listen");
        listener.setDaemon(true);
        listener.start();
        Thread announcer = new Thread(this::announce, "thot-discovery-announce");
        announcer.setDaemon(true);
        announcer.start();
    }

    private void listen() {
        byte[] buffer = new byte[512];
        while (running) {
            try {
                DatagramPacket packet = new DatagramPacket(buffer, buffer.length);
                socket.receive(packet);
                Peer peer = parse(new String(packet.getData(), 0, packet.getLength(), StandardCharsets.UTF_8),
                        packet.getAddress());
                if (peer != null && !peer.deviceId().equals(deviceId)) onPeer.accept(peer);
            } catch (IOException e) {
                if (!running) return;
            }
        }
    }

    private void announce() {
        while (running) {
            byte[] message = (MAGIC + "\n" + deviceId + "\n" + tcpPort + "\n" + (pairing ? "P" : "-") + "\n" + name)
                    .getBytes(StandardCharsets.UTF_8);
            for (InetAddress target : broadcastAddresses()) {
                try {
                    socket.send(new DatagramPacket(message, message.length, target, PORT));
                } catch (IOException ignored) {
                    // An interface without a route; the others still get it.
                }
            }
            try {
                Thread.sleep(INTERVAL_MS);
            } catch (InterruptedException e) {
                return;
            }
        }
    }

    static Peer parse(String text, InetAddress from) {
        String[] parts = text.split("\n", 5);
        if (parts.length < 5 || !parts[0].equals(MAGIC)) return null;
        try {
            int port = Integer.parseInt(parts[2]);
            if (port <= 0 || port > 65535 || parts[1].isBlank()) return null;
            return new Peer(parts[1], parts[4], from, port, parts[3].equals("P"));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** The broadcast address of every active IPv4 network, plus the general one. */
    static List<InetAddress> broadcastAddresses() {
        Set<InetAddress> targets = new LinkedHashSet<>();
        try {
            for (NetworkInterface nic : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!nic.isUp() || nic.isLoopback()) continue;
                for (InterfaceAddress address : nic.getInterfaceAddresses()) {
                    if (address.getBroadcast() != null) targets.add(address.getBroadcast());
                }
            }
        } catch (SocketException | RuntimeException ignored) {
            // Fall back to the general broadcast below.
        }
        try {
            targets.add(InetAddress.getByName("255.255.255.255"));
        } catch (IOException impossible) {
            // A literal address needs no lookup.
        }
        return new ArrayList<>(targets);
    }

    @Override
    public void close() {
        running = false;
        if (socket != null) socket.close();
    }
}
