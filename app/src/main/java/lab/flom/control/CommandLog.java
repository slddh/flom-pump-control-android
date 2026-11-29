package lab.flom.control;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

final class CommandLog {
    private static final int LIMIT = 192 * 1024;
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss.SSS");
    private final File file;
    private final File previous;
    private boolean writeFailed;

    CommandLog(File dir) {
        file = new File(dir, "pump.log");
        previous = new File(dir, "pump.previous.log");
    }

    synchronized void add(String event) {
        try {
            if (file.length() >= LIMIT && !file.renameTo(previous)) {
                throw new IOException("日志轮换失败");
            }
            try (FileOutputStream out = new FileOutputStream(file, true)) {
                String line = DATE.format(LocalDateTime.now()) + "  " + event.replace('\n', ' ') + "\n";
                out.write(line.getBytes(StandardCharsets.UTF_8));
            }
        } catch (IOException e) {
            writeFailed = true;
        }
    }

    synchronized String read(boolean english) {
        try {
            String history = read(previous) + read(file);
            if (!writeFailed) return history;
            return history + (english ? "\nSome log entries could not be saved.\n" : "\n部分操作日志未能写入。\n");
        } catch (IOException e) {
            return (english ? "Could not read log · " : "无法读取日志 · ") + e.getMessage();
        }
    }

    private String read(File source) throws IOException {
        return source.exists() ? new String(Files.readAllBytes(source.toPath()), StandardCharsets.UTF_8) : "";
    }
}
