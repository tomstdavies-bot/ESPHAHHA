package dev.playerfinder;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.SliderWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.Text;

import java.util.*;
import java.util.function.Consumer;

public class FinderScreen extends Screen {
    private static final String[] SORTS = {"Distance", "Name", "Dimension", "Online"};
    private static final int[] COLOURS = {0xFF3333, 0xFF9900, 0xFFFF33, 0x33FF33, 0x33FFFF, 0x3377FF, 0xCC44FF, 0xFFFFFF};
    private static final String[] COLOUR_NAMES = {"Red", "Orange", "Yellow", "Green", "Aqua", "Blue", "Purple", "White"};

    private final Screen parent;
    private final List<ButtonWidget> rows = new ArrayList<>();
    private final List<ButtonWidget> rowColours = new ArrayList<>();
    private final List<Found> shown = new ArrayList<>();
    private String query = "";
    private int sort, page, matches, ticks;

    public FinderScreen(Screen parent) {
        super(Text.literal("Player Finder"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        rows.clear();
        rowColours.clear();
        Config c = PlayerFinder.config;
        int left = 10, w = Math.min(150, width / 2 - 20);
        int y = 24;

        toggle(left, y, w, "Highlighting", c.enabled, v -> c.enabled = v);
        toggle(left, y += 22, w, "Glow (nearby)", c.glow, v -> c.glow = v);
        toggle(left, y += 22, w, "3D box", c.box, v -> c.box = v);
        toggle(left, y += 22, w, "Filled box", c.filled, v -> c.filled = v);
        toggle(left, y += 22, w, "Tracers", c.tracers, v -> c.tracers = v);
        toggle(left, y += 22, w, "Hover names", c.hoverNames, v -> c.hoverNames = v);
        button(left, y += 22, w, "Colour: " + (c.rainbow ? "Rainbow" : colourName(c.colour)), () -> {
            if (c.rainbow) {
                c.rainbow = false;
                c.colour = COLOURS[0];
            } else {
                int next = index(c.colour) + 1;
                if (next >= COLOURS.length) c.rainbow = true;
                else c.colour = COLOURS[next];
            }
            clearAndInit();
        });
        slider(left, y += 22, w, (c.width - 1) / 9.0, v -> c.width = (float) (1 + v * 9),
                () -> "Thickness: " + String.format("%.1f", c.width));
        slider(left, y += 22, w, (c.opacity - 10) / 90.0, v -> c.opacity = (int) Math.round(10 + v * 90),
                () -> "Opacity: " + c.opacity + "%");
        slider(left, y += 22, w, c.maxDistance / 10000.0, v -> c.maxDistance = (int) Math.round(v * 100) * 100,
                () -> "Max distance: " + (c.maxDistance == 0 ? "no limit" : c.maxDistance + "m"));

        int x = left + w + 10, rw = width - x - 10;
        TextFieldWidget search = new TextFieldWidget(textRenderer, x, 24, rw, 18, Text.literal("Search"));
        search.setPlaceholder(Text.literal("Search player name..."));
        search.setText(query);
        search.setChangedListener(s -> {
            query = s;
            page = 0;
            update();
        });
        addDrawableChild(search);

        button(x, 46, rw / 2 - 2, "Sort: " + SORTS[sort], () -> {
            sort = (sort + 1) % SORTS.length;
            clearAndInit();
        });
        button(x + rw / 2 + 2, 46, rw - rw / 2 - 2, "Clear selection", () -> {
            c.selected.clear();
            update();
        });

        int count = Math.max(1, (height - 68 - 30) / 20);
        for (int i = 0; i < count; i++) {
            int row = i;
            rows.add(button(x, 68 + i * 20, rw - 52, "", () -> {
                if (row >= shown.size()) return;
                String name = shown.get(row).name();
                if (!c.selected.remove(name)) c.selected.add(name);
                update();
            }));
            rowColours.add(button(x + rw - 50, 68 + i * 20, 50, "Colour", () -> {
                if (row >= shown.size()) return;
                String name = shown.get(row).name();
                int next = index(c.nameColours.getOrDefault(name, c.colour)) + 1;
                c.nameColours.put(name, COLOURS[next % COLOURS.length]);
                update();
            }));
        }

        button(x, height - 24, 30, "<", () -> {
            page--;
            update();
        });
        button(x + rw - 30, height - 24, 30, ">", () -> {
            page++;
            update();
        });
        button(left, height - 24, w / 2 - 2, "Rescan", () -> PlayerFinder.refreshSaved(client));
        button(left + w / 2 + 2, height - 24, w - w / 2 - 2, "Done", this::close);
        update();
    }

    private void update() {
        double px = client.player == null ? 0 : client.player.getX();
        double py = client.player == null ? 0 : client.player.getY();
        double pz = client.player == null ? 0 : client.player.getZ();
        String here = client.world == null ? "" : client.world.getRegistryKey().getValue().toString();
        String q = query.toLowerCase(Locale.ROOT).trim();

        List<Found> list = new ArrayList<>();
        for (Found f : PlayerFinder.players()) {
            if (q.isEmpty() || close(f.name().toLowerCase(Locale.ROOT), q)) list.add(f);
        }
        Comparator<Found> byDistance = Comparator
                .comparing((Found f) -> !f.dimension().equals(here))
                .thenComparingDouble(f -> f.distance(px, py, pz));
        Comparator<Found> order = switch (sort) {
            case 1 -> Comparator.comparing(Found::name, String.CASE_INSENSITIVE_ORDER);
            case 2 -> Comparator.comparing(Found::dimension).thenComparing(byDistance);
            case 3 -> Comparator.comparing((Found f) -> !f.online()).thenComparing(byDistance);
            default -> byDistance;
        };
        list.sort(order);
        matches = list.size();

        int per = Math.max(1, rows.size());
        page = Math.max(0, Math.min(page, (matches - 1) / per));
        shown.clear();
        shown.addAll(list.subList(Math.min(page * per, matches), Math.min((page + 1) * per, matches)));

        for (int i = 0; i < rows.size(); i++) {
            boolean used = i < shown.size();
            rows.get(i).visible = used;
            rowColours.get(i).visible = used;
            if (!used) continue;
            Found f = shown.get(i);
            String where = f.dimension().equals(here)
                    ? Math.round(f.distance(px, py, pz)) + "m"
                    : f.dimension().replace("minecraft:", "");
            rows.get(i).setMessage(Text.literal((PlayerFinder.config.selected.contains(f.name()) ? "[x] " : "[ ] ")
                    + f.name() + " - " + where + (f.online() ? "" : " (offline)")));
        }
    }

    /** Partial match, or up to two typos. */
    private static boolean close(String name, String q) {
        if (name.contains(q)) return true;
        if (q.length() < 4) return false;
        int[] d = new int[q.length() + 1];
        for (int j = 0; j <= q.length(); j++) d[j] = j;
        for (int i = 1; i <= name.length(); i++) {
            int diagonal = d[0];
            d[0] = i;
            for (int j = 1; j <= q.length(); j++) {
                int old = d[j];
                d[j] = Math.min(Math.min(d[j] + 1, d[j - 1] + 1),
                        diagonal + (name.charAt(i - 1) == q.charAt(j - 1) ? 0 : 1));
                diagonal = old;
            }
        }
        return d[q.length()] <= 2;
    }

    @Override
    public void tick() {
        if (ticks++ % 20 == 0) update();
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        super.render(context, mouseX, mouseY, delta);
        context.drawCenteredTextWithShadow(textRenderer, title, width / 2, 8, 0xFFFFFFFF);
        String info = matches + " found, " + PlayerFinder.config.selected.size() + " selected";
        context.drawCenteredTextWithShadow(textRenderer, info, (Math.min(150, width / 2 - 20) + 20 + width) / 2,
                height - 18, 0xFFAAAAAA);
    }

    @Override
    public void close() {
        PlayerFinder.config.save();
        client.setScreen(parent);
    }

    private ButtonWidget button(int x, int y, int w, String label, Runnable action) {
        return addDrawableChild(ButtonWidget.builder(Text.literal(label), b -> action.run())
                .dimensions(x, y, w, 20).build());
    }

    private void toggle(int x, int y, int w, String label, boolean value, Consumer<Boolean> set) {
        button(x, y, w, label + ": " + (value ? "ON" : "OFF"), () -> {
            set.accept(!value);
            clearAndInit();
        });
    }

    private void slider(int x, int y, int w, double start, Consumer<Double> set, java.util.function.Supplier<String> label) {
        addDrawableChild(new SliderWidget(x, y, w, 20, Text.literal(label.get()), Math.max(0, Math.min(1, start))) {
            @Override
            protected void updateMessage() {
                setMessage(Text.literal(label.get()));
            }

            @Override
            protected void applyValue() {
                set.accept(value);
            }
        });
    }

    private static int index(int colour) {
        for (int i = 0; i < COLOURS.length; i++) if (COLOURS[i] == colour) return i;
        return -1;
    }

    private static String colourName(int colour) {
        int i = index(colour);
        return i < 0 ? "Custom" : COLOUR_NAMES[i];
    }
}
