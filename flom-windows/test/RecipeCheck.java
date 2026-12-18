package lab.flom.control;

import java.nio.file.*;
import java.util.List;

public final class RecipeCheck {
    public static void main(String[] args) throws Exception {
        Path file = Files.createTempFile("flom-recipe-test-", ".dat");
        try {
            PumpProgram p=PumpProgram.decode("500:25,1000:60");
            List<Recipe> plans=List.of(new Recipe("定时停泵",true,p),new Recipe("Manual start",false,p));
            Recipe.save(file,plans);
            if (!plans.equals(Recipe.load(file))) throw new AssertionError("recipe round trip");
            if (!plans.get(0).resolve(600).encode().equals("600:25,1000:60")) throw new AssertionError("live setpoint");
            if (!plans.get(1).resolve(600).equals(p)) throw new AssertionError("manual setpoint");
            try {
                plans.get(0).resolve(0);
                throw new AssertionError("missing setpoint");
            } catch(IllegalArgumentException expected) {}
            Files.writeString(file,"broken");
            try {
                Recipe.load(file);
                throw new AssertionError("corrupt file accepted");
            } catch(java.io.IOException expected) {}
            System.out.println("PASS: bilingual recipe persistence, trigger resolution and invalid data");
        } finally { Files.deleteIfExists(file); }
    }
}
