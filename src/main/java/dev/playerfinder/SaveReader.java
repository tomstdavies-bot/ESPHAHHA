package dev.playerfinder;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.zip.GZIPInputStream;

/** Read-only reader for the world's playerdata files. Never writes to the save. */
public final class SaveReader {
    public static List<Found> read(Path playerData, Map<UUID, String> names) {
        List<Found> out = new ArrayList<>();
        if (!Files.isDirectory(playerData)) return out;
        try (DirectoryStream<Path> files = Files.newDirectoryStream(playerData, "*.dat")) {
            for (Path file : files) {
                try (DataInputStream in = new DataInputStream(new BufferedInputStream(
                        new GZIPInputStream(Files.newInputStream(file))))) {
                    UUID id = UUID.fromString(file.getFileName().toString().replace(".dat", ""));
                    if (in.readByte() != 10) continue;
                    in.readUTF();
                    Map<?, ?> root = (Map<?, ?>) tag(in, 10, 0);
                    if (!(root.get("Pos") instanceof List<?> pos) || pos.size() != 3) continue;
                    String name = names.get(id);
                    if (name == null && root.get("bukkit") instanceof Map<?, ?> b
                            && b.get("lastKnownName") instanceof String s) name = s;
                    if (name == null) name = "unknown-" + id.toString().substring(0, 8);
                    String dim = root.get("Dimension") instanceof String d ? d : "minecraft:overworld";
                    out.add(new Found(id, name, (Double) pos.get(0), (Double) pos.get(1),
                            (Double) pos.get(2), dim, false));
                } catch (Exception ignored) {
                    // skip damaged or unrelated files
                }
            }
        } catch (IOException ignored) {
        }
        return out;
    }

    private static Object tag(DataInputStream in, int type, int depth) throws IOException {
        if (depth > 512) throw new IOException("too deep");
        switch (type) {
            case 1: return in.readByte();
            case 2: return in.readShort();
            case 3: return in.readInt();
            case 4: return in.readLong();
            case 5: return in.readFloat();
            case 6: return in.readDouble();
            case 7: return skip(in, in.readInt());
            case 8: return in.readUTF();
            case 9: {
                int element = in.readByte();
                int n = in.readInt();
                List<Object> list = new ArrayList<>();
                for (int i = 0; i < n; i++) list.add(tag(in, element, depth + 1));
                return list;
            }
            case 10: {
                Map<String, Object> map = new HashMap<>();
                for (int t = in.readByte(); t != 0; t = in.readByte()) {
                    String key = in.readUTF();
                    map.put(key, tag(in, t, depth + 1));
                }
                return map;
            }
            case 11: return skip(in, in.readInt() * 4L);
            case 12: return skip(in, in.readInt() * 8L);
            default: throw new IOException("bad tag " + type);
        }
    }

    private static Object skip(DataInputStream in, long n) throws IOException {
        in.skipNBytes(n);
        return null;
    }
}
