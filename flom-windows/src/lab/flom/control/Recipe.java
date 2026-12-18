package lab.flom.control;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;

/** A named, local-only automation recipe. It contains no device or connection state. */
record Recipe(String name, boolean running, PumpProgram plan) {
    private static final String HEADER = "FLOM-RECIPES\t1";

    Recipe {
        if (name == null || name.isBlank()) throw new IllegalArgumentException("Recipe name is required");
        if (name.trim().length() > 40) throw new IllegalArgumentException("Recipe name exceeds 40 characters");
        name = name.trim();
        if (plan == null) throw new IllegalArgumentException("Recipe plan is required");
    }

    /** Resolve the first flow of a running-trigger recipe from the confirmed live value. */
    PumpProgram resolve(int currentFlow) {
        if (!running) return plan;
        if (!FlomProtocol.validFlow(currentFlow)) throw new IllegalArgumentException("Invalid confirmed flow");
        ArrayList<PumpProgram.Step> steps = new ArrayList<>(plan.steps());
        PumpProgram.Step first = steps.get(0);
        steps.set(0, new PumpProgram.Step(currentFlow, first.seconds()));
        return new PumpProgram(steps);
    }

    /** Load the UTF-8, versioned recipe file. Malformed files fail closed. */
    static List<Recipe> load(Path file) throws IOException {
        if (file == null) throw new IllegalArgumentException("Recipe file is required");
        if (!Files.exists(file)) return List.of();
        List<String> lines = Files.readAllLines(file, StandardCharsets.UTF_8);
        if (lines.isEmpty() || !HEADER.equals(lines.get(0)))
            throw new IOException("Unsupported or invalid recipe file");
        ArrayList<Recipe> result = new ArrayList<>();
        for (int i = 1; i < lines.size(); i++) {
            String line = lines.get(i);
            if (line.isEmpty()) continue;
            String[] fields = line.split("\\t", -1);
            if (fields.length != 3) throw new IOException("Invalid recipe entry at line " + (i + 1));
            try {
                String name = new String(Base64.getUrlDecoder().decode(fields[0]), StandardCharsets.UTF_8);
                boolean running;
                if (fields[1].equals("1")) running = true;
                else if (fields[1].equals("0")) running = false;
                else throw new IllegalArgumentException("Invalid trigger");
                result.add(new Recipe(name, running, PumpProgram.decode(fields[2])));
            } catch (RuntimeException e) {
                throw new IOException("Invalid recipe entry at line " + (i + 1), e);
            }
        }
        return List.copyOf(result);
    }

    /** Atomically replace the local recipe file after the complete new contents are written. */
    static void save(Path file, List<Recipe> items) throws IOException {
        if (file == null || items == null) throw new IllegalArgumentException("Recipe file and items are required");
        ArrayList<String> lines = new ArrayList<>(items.size() + 1);
        lines.add(HEADER);
        for (Recipe recipe : items) {
            if (recipe == null) throw new IllegalArgumentException("Recipe cannot be null");
            String name = Base64.getUrlEncoder().withoutPadding()
                    .encodeToString(recipe.name().getBytes(StandardCharsets.UTF_8));
            lines.add(name + "\t" + (recipe.running() ? "1" : "0") + "\t" + recipe.plan().encode());
        }
        Path absolute = file.toAbsolutePath();
        Path parent = absolute.getParent();
        if (parent != null) Files.createDirectories(parent);
        Path temp = Files.createTempFile(parent, "flom-recipes-", ".tmp");
        try {
            Files.write(temp, lines, StandardCharsets.UTF_8);
            try {
                Files.move(temp, absolute, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(temp, absolute, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temp);
        }
    }
}
