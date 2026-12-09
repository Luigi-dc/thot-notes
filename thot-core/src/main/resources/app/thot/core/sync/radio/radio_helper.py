# Thot's Bluetooth LE and Wi-Fi through D-Bus, for systems without bluetoothctl,
# busctl and nmcli (the Flatpak sandbox). Started by HelperRadio; one JSON request
# per line on stdin, one JSON reply per line on stdout. It stays alive between
# requests because BlueZ ends a scan, and NetworkManager a temporary network, when
# the client that started them goes away. Ends when stdin closes.
import json
import sys
import time

from gi.repository import Gio, GLib

BLUEZ = "org.bluez"
NM = "org.freedesktop.NetworkManager"
NM_PATH = "/org/freedesktop/NetworkManager"
ACTIVATED = 2
DEACTIVATED = 4

bus = Gio.bus_get_sync(Gio.BusType.SYSTEM, None)


def call(name, path, interface, method, args=None, reply=None, timeout_ms=30000):
    result = bus.call_sync(name, path, interface, method, args,
                           GLib.VariantType(reply) if reply else None, 0, timeout_ms, None)
    return result.unpack() if result is not None else ()


def prop(name, path, interface, key):
    return call(name, path, "org.freedesktop.DBus.Properties", "Get",
                GLib.Variant("(ss)", (interface, key)), "(v)")[0]


def objects():
    return call(BLUEZ, "/", "org.freedesktop.DBus.ObjectManager", "GetManagedObjects",
                None, "(a{oa{sa{sv}}})")[0]


def adapter():
    for path, interfaces in objects().items():
        if "org.bluez.Adapter1" in interfaces:
            return path, interfaces["org.bluez.Adapter1"]
    return None, None


def wifi_device():
    for device in call(NM, NM_PATH, NM, "GetDevices", None, "(ao)")[0]:
        if prop(NM, device, NM + ".Device", "DeviceType") == 2:
            return device
    return None


def check(_):
    path, _properties = adapter()
    return {"radio": path is not None and wifi_device() is not None}


def scan(request):
    path, properties = adapter()
    if path is None or not properties.get("Powered"):
        return {"devices": []}
    service = request["service"]
    call(BLUEZ, path, "org.bluez.Adapter1", "SetDiscoveryFilter", GLib.Variant("(a{sv})", ({
        "UUIDs": GLib.Variant("as", [service]),
        "Transport": GLib.Variant("s", "le"),
    },)))
    call(BLUEZ, path, "org.bluez.Adapter1", "StartDiscovery")
    found = []
    try:
        until = time.monotonic() + request["timeoutMs"] / 1000
        while time.monotonic() < until and not found:
            time.sleep(0.3)
            for device, interfaces in objects().items():
                info = interfaces.get("org.bluez.Device1")
                # Only devices heard by the running scan carry an RSSI.
                if info and "RSSI" in info and service in [u.lower() for u in info.get("UUIDs", [])]:
                    found.append(device)
    finally:
        call(BLUEZ, path, "org.bluez.Adapter1", "StopDiscovery")
    return {"devices": found}


def connect(request):
    device = request["device"]
    call(BLUEZ, device, "org.bluez.Device1", "Connect", timeout_ms=20000)
    until = time.monotonic() + 15
    while time.monotonic() < until:
        known = objects()
        characteristics = {}
        for path, interfaces in known.items():
            info = interfaces.get("org.bluez.GattCharacteristic1")
            if info and path.startswith(device + "/"):
                characteristics[info["UUID"].lower()] = path
        if known.get(device, {}).get("org.bluez.Device1", {}).get("ServicesResolved") and characteristics:
            return {"characteristics": characteristics}
        time.sleep(0.2)
    call(BLUEZ, device, "org.bluez.Device1", "Disconnect")
    raise IOError("Thot's service not found")


def read(request):
    value = call(BLUEZ, request["path"], "org.bluez.GattCharacteristic1", "ReadValue",
                 GLib.Variant("(a{sv})", ({},)), "(ay)")[0]
    return {"value": list(value)}


def write(request):
    call(BLUEZ, request["path"], "org.bluez.GattCharacteristic1", "WriteValue",
         GLib.Variant("(aya{sv})", (bytes(request["value"]), {"type": GLib.Variant("s", "request")})))
    return {}


def disconnect(request):
    call(BLUEZ, request["device"], "org.bluez.Device1", "Disconnect")
    return {}


def join(request):
    device = wifi_device()
    if device is None:
        raise IOError("No Wi-Fi device")
    home = "/"
    active = prop(NM, device, NM + ".Device", "ActiveConnection")
    if active != "/":
        home = prop(NM, active, NM + ".Connection.Active", "Connection")
    try:
        call(NM, device, NM + ".Device.Wireless", "RequestScan", GLib.Variant("(a{sv})", ({},)))
    except GLib.Error:
        pass  # A scan is already running.
    settings = {
        "connection": {"id": GLib.Variant("s", "thot-sync-temporary"),
                       "type": GLib.Variant("s", "802-11-wireless"),
                       "autoconnect": GLib.Variant("b", False)},
        "802-11-wireless": {"ssid": GLib.Variant("ay", request["ssid"].encode()),
                            "mode": GLib.Variant("s", "infrastructure")},
        "802-11-wireless-security": {"key-mgmt": GLib.Variant("s", "wpa-psk"),
                                     "psk": GLib.Variant("s", request["password"])},
    }
    # Volatile and bound to this process: nothing stays on the system, and the
    # computer leaves the temporary network even if Thot is killed.
    options = {"persist": GLib.Variant("s", "volatile"),
               "bind-activation": GLib.Variant("s", "dbus-client")}
    until = time.monotonic() + 25
    error = "timeout"
    while time.monotonic() < until:
        _connection, active, _result = call(NM, NM_PATH, NM, "AddAndActivateConnection2",
                                            GLib.Variant("(a{sa{sv}}ooa{sv})", (settings, device, "/", options)),
                                            "(ooa{sv})")
        try:
            while time.monotonic() < until:
                state = prop(NM, active, NM + ".Connection.Active", "State")
                if state == ACTIVATED:
                    return {"active": active, "home": home, "device": device}
                if state == DEACTIVATED:
                    break
                time.sleep(0.3)
        except GLib.Error as e:
            error = e.message  # The attempt failed and its object is gone.
        time.sleep(2)
    raise IOError("Could not join the network: " + error)


def leave(request):
    try:
        call(NM, NM_PATH, NM, "DeactivateConnection", GLib.Variant("(o)", (request["active"],)))
    except GLib.Error:
        pass  # Already gone with the phone's network.
    home, device = request["home"], request["device"]
    if home == "/":
        return {}
    # NetworkManager usually goes back by itself; help it if it does not.
    until = time.monotonic() + 15
    while time.monotonic() < until:
        active = prop(NM, device, NM + ".Device", "ActiveConnection")
        if active != "/" and prop(NM, active, NM + ".Connection.Active", "Connection") == home:
            return {}
        time.sleep(0.5)
    call(NM, NM_PATH, NM, "ActivateConnection", GLib.Variant("(ooo)", (home, device, "/")))
    return {}


COMMANDS = {"check": check, "scan": scan, "connect": connect, "read": read, "write": write,
            "disconnect": disconnect, "join": join, "leave": leave}

for line in sys.stdin:
    request = json.loads(line)
    try:
        reply = COMMANDS[request["op"]](request)
    except Exception as e:
        reply = {"error": str(e)}
    print(json.dumps(reply), flush=True)
