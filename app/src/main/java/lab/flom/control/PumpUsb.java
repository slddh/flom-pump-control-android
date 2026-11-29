package lab.flom.control;

import android.hardware.usb.UsbDevice;
import android.hardware.usb.UsbDeviceConnection;
import android.hardware.usb.UsbManager;

import com.hoho.android.usbserial.driver.UsbSerialDriver;
import com.hoho.android.usbserial.driver.UsbSerialPort;
import com.hoho.android.usbserial.driver.UsbSerialProber;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

final class PumpUsb {
    static final class Port {
        final UsbDevice device;
        final UsbSerialPort serial;
        final String label;

        Port(UsbSerialDriver driver, UsbSerialPort serial) {
            device = driver.getDevice();
            this.serial = serial;
            String product = device.getProductName();
            if (product == null || product.isEmpty()) {
                product = driver.getClass().getSimpleName().replace("SerialDriver", "");
            }
            label = String.format(Locale.ROOT, "%s · %04X:%04X · #%d", product,
                    device.getVendorId(), device.getProductId(), serial.getPortNumber() + 1);
        }
    }

    static List<Port> ports(UsbManager manager) {
        List<Port> ports = new ArrayList<>();
        List<UsbSerialDriver> drivers = UsbSerialProber.getDefaultProber().findAllDrivers(manager);
        drivers.sort(Comparator.comparingInt(driver -> driver.getDevice().getDeviceId()));
        for (UsbSerialDriver driver : drivers) {
            for (UsbSerialPort serial : driver.getPorts()) ports.add(new Port(driver, serial));
        }
        return ports;
    }

    static PumpSession.Serial open(UsbManager manager, Port port, int stopBits) throws IOException {
        UsbDeviceConnection device = manager.openDevice(port.device);
        if (device == null) throw new PumpText.Problem(PumpText.msg("USB 设备无法打开，请检查连接与权限",
                "Unable to open the USB device. Check the cable and USB permission."));
        UsbSerialPort serial = port.serial;
        try {
            serial.open(device);
            serial.setParameters(9600, 8, stopBits, UsbSerialPort.PARITY_NONE);
            serial.setFlowControl(UsbSerialPort.FlowControl.NONE);
        } catch (IOException | RuntimeException e) {
            if (serial.isOpen()) {
                try { serial.close(); } catch (IOException ignored) { device.close(); }
            } else {
                device.close();
            }
            throw e;
        }
        return new PumpSession.Serial() {
            @Override public int read(byte[] buffer, int timeoutMs) throws IOException {
                return serial.read(buffer, timeoutMs);
            }

            @Override public void write(byte[] bytes, int timeoutMs) throws IOException {
                serial.write(bytes, timeoutMs);
            }

            @Override public void close() throws IOException { serial.close(); }
        };
    }
}
