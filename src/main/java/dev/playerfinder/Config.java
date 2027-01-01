package dev.playerfinder;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

public class Config {
    public boolean enabled = true, glow = true, box = true, filled = false, tracers = false, hoverNames = true;
    public boolean rainbow = false;
    public int colour = 0xFF3333;
    public int opacity = 100;      // percent, boxes and tracers
    public float width = 2.5f;
    public int maxDistance = 0;    // 0 = no limit
    public int maxDrawn = 500;
    public Set<String> selected = new LinkedHashSet<>();
    public Map<String, Integer> nameColours = new HashMap<>();

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    private static Path file() {
        return FabricLoader.getInstance().getConfigDir().resolve("playerfinder.json");
    }

    public static Config load() {
        try {
            Config c = GSON.fromJson(Files.readString(file()), Config.class);
            if (c != null) return c;
        } catch (Exception ignored) {
        }
        return new Config();
    }

    public void save() {
        try {
            Files.writeString(file(), GSON.toJson(this));
        } catch (Exception e) {
            System.err.println("[PlayerFinder] could not save settings: " + e);
        }
    }
}
