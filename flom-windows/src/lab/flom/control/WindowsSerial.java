package lab.flom.control;

import com.fazecast.jSerialComm.SerialPort;

import java.io.IOException;
import java.util.Arrays;
import java.util.Comparator;

/** Windows serial transport matching the FLOM PumpSession.Serial contract. */
public final class WindowsSerial implements PumpSession.Serial {
    private final SerialPort port;

    private WindowsSerial(SerialPort port) { this.port = port; }

    /** Lists system port names only; it does not open any port. */
    public static String[] ports() {
        String[] names = Arrays.stream(SerialPort.getCommPorts())
                .map(SerialPort::getSystemPortName)
                .filter(name -> name != null && name.matches("(?i)COM[0-9]+"))
                .distinct()
                .sorted(Comparator.comparingInt(WindowsSerial::comNumber))
                .toArray(String[]::new);
        return names;
    }

    private static int comNumber(String name) {
        try { return Integer.parseInt(name.substring(3)); }
        catch (RuntimeException ignored) { return Integer.MAX_VALUE; }
    }

    /** Opens at 9600 baud, 8 data bits, no parity, two stop bits. */
    public static WindowsSerial open(String name) throws IOException { return open(name, false); }

    /** @param oneStopBit true selects 8N1; false selects the default 8N2. */
    public static WindowsSerial open(String name, boolean oneStopBit) throws IOException {
        if (name == null || !name.matches("(?i)COM[0-9]+"))
            throw new IllegalArgumentException("Expected a Windows COM port name");
        SerialPort serial = SerialPort.getCommPort(name);
        int stopBits = oneStopBit ? SerialPort.ONE_STOP_BIT : SerialPort.TWO_STOP_BITS;
        if (!serial.setComPortParameters(9600, 8, stopBits, SerialPort.NO_PARITY))
            throw new IOException("Unable to configure serial port " + name);
        if (!serial.setFlowControl(SerialPort.FLOW_CONTROL_DISABLED))
            throw new IOException("Cannot disable flow control on " + name);
        if (!serial.openPort()) throw new IOException("Unable to open serial port " + name);
        return new WindowsSerial(serial);
    }

    /** Reads at most buffer.length bytes, returning 0 when the timeout expires. */
    public synchronized int read(byte[] buffer, int timeoutMs) throws IOException {
        checkBuffer(buffer, timeoutMs);
        if (!port.setComPortTimeouts(SerialPort.TIMEOUT_READ_SEMI_BLOCKING, Math.max(1, timeoutMs), 0))
            throw new IOException("Cannot set read timeout on " + port.getSystemPortName());
        long count = port.readBytes(buffer, buffer.length);
        if (count < 0) throw new IOException("Serial read failed on " + port.getSystemPortName());
        return Math.toIntExact(count);
    }

    /** Writes all bytes or throws if the configured timeout prevents completion. */
    public synchronized void write(byte[] bytes, int timeoutMs) throws IOException {
        checkBuffer(bytes, timeoutMs);
        if (!port.setComPortTimeouts(SerialPort.TIMEOUT_WRITE_BLOCKING, 0, Math.max(1, timeoutMs)))
            throw new IOException("Cannot set write timeout on " + port.getSystemPortName());
        long count = port.writeBytes(bytes, bytes.length);
        if (count != bytes.length) throw new IOException("Serial write incomplete on " + port.getSystemPortName());
    }

    private static void checkBuffer(byte[] bytes, int timeoutMs) {
        if (bytes == null) throw new NullPointerException("buffer");
        if (timeoutMs < 0) throw new IllegalArgumentException("timeoutMs must be non-negative");
    }

    @Override public synchronized void close() throws IOException {
        if (port.isOpen() && !port.closePort()) throw new IOException("Unable to close serial port " + port.getSystemPortName());
    }
}
