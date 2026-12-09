package app.thot.core.sync.radio;

import java.io.Closeable;
import java.io.IOException;
import java.util.List;

/** What a computer needs to reach a nearby phone without a common network. */
public interface NearbyRadio {

    /** A Bluetooth LE connection to a device that exposes Thot's service. */
    interface Link extends Closeable {
        byte[] read(String characteristic) throws IOException;

        void write(String characteristic, byte[] value) throws IOException;

        @Override
        void close();
    }

    /** Connects to the Thot devices heard within {@code timeoutMs}. */
    List<Link> scan(long timeoutMs) throws IOException;

    /**
     * Moves this computer to a temporary Wi-Fi network; closing the result
     * brings it back to the network it was on.
     */
    Closeable joinNetwork(String ssid, String password) throws IOException;
}
