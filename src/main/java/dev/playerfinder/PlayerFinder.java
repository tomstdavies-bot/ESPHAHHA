package dev.playerfinder;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.render.DrawStyle;
import net.minecraft.client.util.InputUtil;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.server.integrated.IntegratedServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.WorldSavePath;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.debug.gizmo.GizmoDrawing;
import net.minecraft.world.debug.gizmo.TextGizmo;
import org.lwjgl.glfw.GLFW;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

public class PlayerFinder implements ClientModInitializer {
    public static Config config = new Config();

    private static volatile List<Found> saved = List.of();
    private static volatile List<Found> online = List.of();
    private static volatile List<Found> all = List.of();
    private static Object currentServer;
    private static String hover;
    private static int ticks;

    @Override
    public void onInitializeClient() {
        config = Config.load();
        KeyBinding.Category category = KeyBinding.Category.create(Identifier.of("playerfinder", "main"));
        KeyBinding toggle = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.playerfinder.toggle", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_H, category));
        KeyBinding open = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.playerfinder.open", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_J, category));

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (toggle.wasPressed()) {
                config.enabled = !config.enabled;
                config.save();
                if (client.player != null) {
                    client.player.sendMessage(Text.literal("Player Finder " + (config.enabled ? "ON" : "OFF")), true);
                }
            }
            while (open.wasPressed()) client.setScreen(new FinderScreen(null));

            IntegratedServer server = client.getServer();
            if (server != currentServer) {
                currentServer = server;
                saved = List.of();
                online = List.of();
                all = List.of();
                if (server != null) refreshSaved(client);
            }
            if (client.world != null && ticks++ % 10 == 0) refresh(client);
        });

        WorldRenderEvents.BEFORE_DEBUG_RENDER.register(context -> draw(MinecraftClient.getInstance()));

        HudElementRegistry.addLast(Identifier.of("playerfinder", "hover"), (ctx, tickCounter) -> {
            MinecraftClient mc = MinecraftClient.getInstance();
            if (hover != null && config.enabled && config.hoverNames) {
                ctx.drawCenteredTextWithShadow(mc.textRenderer, hover,
                        ctx.getScaledWindowWidth() / 2, ctx.getScaledWindowHeight() / 2 - 20, 0xFFFFFFFF);
            }
        });
    }

    public static List<Found> players() {
        return all;
    }

    /** Re-reads the save, so offline players are up to date. Runs off the game thread. */
    public static void refreshSaved(MinecraftClient client) {
        IntegratedServer server = client.getServer();
        if (server == null) return;
        Path playerData = server.getSavePath(WorldSavePath.PLAYERDATA);
        Path cache = client.runDirectory.toPath().resolve("usercache.json");
        Thread thread = new Thread(() -> {
            Map<UUID, String> names = new HashMap<>();
            try {
                for (JsonElement e : JsonParser.parseString(Files.readString(cache)).getAsJsonArray()) {
                    JsonObject o = e.getAsJsonObject();
                    names.put(UUID.fromString(o.get("uuid").getAsString()), o.get("name").getAsString());
                }
            } catch (Exception ignored) {
            }
            List<Found> result = SaveReader.read(playerData, names);
            if (client.getServer() == server) saved = result;
        }, "playerfinder-reader");
        thread.setDaemon(true);
        thread.start();
    }

    private static void refresh(MinecraftClient client) {
        IntegratedServer server = client.getServer();
        if (server != null) {
            // Every player on the server, loaded near you or not (includes fake-player bots).
            server.execute(() -> {
                List<Found> list = new ArrayList<>();
                for (ServerPlayerEntity p : server.getPlayerManager().getPlayerList()) {
                    Vec3d pos = p.getEntityPos();
                    list.add(new Found(p.getUuid(), p.getName().getString(), pos.x, pos.y, pos.z,
                            p.getEntityWorld().getRegistryKey().getValue().toString(), true));
                }
                online = list;
            });
        }
        Map<UUID, Found> merged = new LinkedHashMap<>();
        for (Found f : saved) merged.put(f.id(), f);
        for (Found f : online) merged.put(f.id(), f);
        String dimension = client.world.getRegistryKey().getValue().toString();
        for (PlayerEntity p : client.world.getPlayers()) {
            Vec3d pos = p.getEntityPos();
            merged.put(p.getUuid(), new Found(p.getUuid(), p.getName().getString(),
                    pos.x, pos.y, pos.z, dimension, true));
        }
        if (client.player != null) merged.remove(client.player.getUuid());
        all = new ArrayList<>(merged.values());
    }

    public static boolean wanted(String name) {
        return config.selected.isEmpty() || config.selected.contains(name);
    }

    public static boolean shouldGlow(Entity e) {
        MinecraftClient mc = MinecraftClient.getInstance();
        return config.enabled && config.glow && e instanceof PlayerEntity && e.getEntityWorld().isClient()
                && e != mc.player && mc.player != null && wanted(e.getName().getString())
                && (config.maxDistance == 0 || e.distanceTo(mc.player) <= config.maxDistance);
    }

    public static int colourFor(String name) {
        if (config.rainbow) {
            float hue = (System.currentTimeMillis() % 3000) / 3000f;
            return java.awt.Color.HSBtoRGB(hue, 1f, 1f) & 0xFFFFFF;
        }
        return config.nameColours.getOrDefault(name, config.colour);
    }

    private static void draw(MinecraftClient client) {
        hover = null;
        if (!config.enabled || client.player == null || client.world == null) return;
        Vec3d camera = client.gameRenderer.getCamera().getCameraPos();
        Vec3d look = client.player.getRotationVec(1f);
        String dimension = client.world.getRegistryKey().getValue().toString();

        List<Found> targets = new ArrayList<>();
        for (Found f : all) {
            if (!f.dimension().equals(dimension) || !wanted(f.name())) continue;
            if (config.maxDistance > 0 && f.distance(camera.x, camera.y, camera.z) > config.maxDistance) continue;
            targets.add(f);
        }
        targets.sort(Comparator.comparingDouble(f -> f.distance(camera.x, camera.y, camera.z)));

        double best = 0.995; // how close to the crosshair counts as hovering
        int count = Math.min(targets.size(), config.maxDrawn);
        for (int i = 0; i < count; i++) {
            Found f = targets.get(i);
            double x = f.x(), y = f.y(), z = f.z();
            PlayerEntity loaded = client.world.getPlayerByUuid(f.id());
            if (loaded != null) {
                Vec3d p = loaded.getLerpedPos(client.getRenderTickCounter().getTickProgress(true));
                x = p.x; y = p.y; z = p.z;
            }
            Vec3d toCentre = new Vec3d(x, y + 0.9, z).subtract(camera);
            double distance = toCentre.length();
            // Far players are drawn closer, in the same direction, so they never get cut off.
            double scale = distance > 64 ? 64 / distance : 1;
            Vec3d centre = camera.add(toCentre.multiply(scale));
            double size = Math.max(scale, 0.35);
            Box box = new Box(centre.x - 0.35 * size, centre.y - 0.95 * size, centre.z - 0.35 * size,
                    centre.x + 0.35 * size, centre.y + 0.95 * size, centre.z + 0.35 * size);

            int rgb = colourFor(f.name());
            int argb = (config.opacity * 255 / 100) << 24 | rgb;
            if (config.box || config.filled) {
                int fill = (config.opacity * 80 / 100) << 24 | rgb;
                DrawStyle style = !config.filled ? DrawStyle.stroked(argb, config.width)
                        : config.box ? DrawStyle.filledAndStroked(argb, config.width, fill)
                        : DrawStyle.filled(fill);
                GizmoDrawing.box(box, style).ignoreOcclusion();
            }
            if (config.tracers) {
                GizmoDrawing.line(camera.add(look.multiply(1.0)), centre, argb, config.width).ignoreOcclusion();
            }
            double aim = toCentre.normalize().dotProduct(look);
            if (config.hoverNames && aim > best) {
                best = aim;
                hover = f.name() + "  " + Math.round(distance) + "m" + (f.online() ? "" : "  (offline)");
                GizmoDrawing.text(f.name(), centre.add(0, 1.3 * size, 0),
                        TextGizmo.Style.centered(0xFF000000 | rgb).scaled((float) (0.6 * size))).ignoreOcclusion();
            }
        }
    }
}
