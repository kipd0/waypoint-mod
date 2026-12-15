package dev.beacontrail;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.*;
import java.util.*;
import java.util.regex.Pattern;
import static java.nio.file.StandardCopyOption.*;

final class Atlas {
    static final String OVERWORLD = "minecraft:overworld";
    static final String NETHER = "minecraft:the_nether";
    static final int[] COLORS = {0xff57ebc8, 0xff6ad7ff, 0xff709aff, 0xffb08aff, 0xfff483d6,
                                 0xffff7179, 0xffffa253, 0xffffda61, 0xff9ae66d, 0xfff5f9ff};
    static final int MAX_NAME = 32;
    private static final Gson JSON = new GsonBuilder().setPrettyPrinting().create();
    private int format = 1;
    private int nextMark = 1;
    private int nextGroup = 1;
    private ArrayList<Group> groups = new ArrayList<>();
    private ArrayList<Mark> marks = new ArrayList<>();

    record Group(int id, String name, boolean hidden) {}

    record Coordinates(double x, double y, double z) {
        static final int LIMIT = 30_000_000;
        private static final Pattern NUMBER = Pattern.compile("[+-]?(?:[0-9]+(?:\\.[0-9]*)?|\\.[0-9]+)");

        static Coordinates parse(String text) {
            String[] parts = text.strip().split("\\s*,\\s*|\\s+", -1);
            if (parts.length != 3) return null;
            double[] value = new double[3];
            for (int i=0; i<3; i++) {
                if (!NUMBER.matcher(parts[i]).matches()) return null;
                value[i] = Double.parseDouble(parts[i]);
                if (Math.abs(value[i]) > LIMIT) return null;
            }
            return new Coordinates(value[0],value[1],value[2]);
        }

        boolean contains(Projection p) {
            return Math.floor(x)==Math.floor(p.x()) && Math.floor(y)==Math.floor(p.y())
                && Math.floor(z)==Math.floor(p.z());
        }
    }

    record Mark(String name, String dimension, double x, double y, double z,
                int group, int color, int radius, boolean hidden) {
        Projection in(String destination) {
            if (dimension.equals(destination)) return new Projection(this, 1);
            if (OVERWORLD.equals(dimension) && NETHER.equals(destination)) return new Projection(this, 1.0/8);
            if (NETHER.equals(dimension) && OVERWORLD.equals(destination)) return new Projection(this, 8);
            return null;
        }

        Mark edit(String label, int category, int argb, int size, boolean hide) {
            return new Mark(label, dimension, x, y, z, category, argb, size, hide);
        }
    }

    // A display-only view. Always derive it from the original, including after repeated portal trips.
    record Projection(Mark source, double scale) {
        double x() { return source.x * scale; }
        double y() { return source.y; }
        double z() { return source.z * scale; }

        String label(String name) {
            if (scale == 1) return name;
            return (OVERWORLD.equals(source.dimension) ? "[OW] " : "[N] ") + name;
        }

        long distance(double px, double py, double pz) {
            double dx=x()-px, dy=y()-py, dz=z()-pz;
            return Math.round(Math.sqrt(dx*dx + dy*dy + dz*dz));
        }

        String coordinates() {
            return (int)Math.floor(x()) + "   " + (int)Math.floor(y()) + "   " + (int)Math.floor(z());
        }
    }

    Atlas() { groups.add(new Group(0, "General", false)); }

    List<Group> groups() { return Collections.unmodifiableList(groups); }
    List<Mark> marks() { return Collections.unmodifiableList(marks); }

    Group group(int id) {
        for (Group g : groups) if (g.id == id) return g;
        return groups.getFirst();
    }

    Projection visibleIn(Mark m, String dimension) {
        return m.hidden || group(m.group).hidden ? null : m.in(dimension);
    }

    // Search the same blocks shown by the manager, including hidden and converted marks.
    List<Projection> at(Coordinates xyz, String dimension) {
        return marks.stream().map(m -> m.in(dimension)).filter(Objects::nonNull)
            .filter(xyz::contains).toList();
    }

    Mark draft(String dimension, double x, double y, double z) {
        return new Mark("Waypoint " + nextMark, dimension, x, y, z, 0,
            COLORS[(nextMark-1) % COLORS.length], 4, false);
    }

    void put(Mark old, Mark updated) {
        if (old == null) {
            marks.addFirst(updated);
            nextMark++;
        } else {
            marks.set(index(old), updated);
        }
    }

    // Two marks with identical names and coordinates must still be independently editable.
    private int index(Mark m) {
        for (int i=0; i<marks.size(); i++) if (marks.get(i)==m) return i;
        throw new IllegalArgumentException("Unknown waypoint");
    }

    void delete(Mark m) { marks.remove(index(m)); }

    boolean nameTaken(Group except, String name) {
        return groups.stream().anyMatch(g -> g != except && g.name.equalsIgnoreCase(name.strip()));
    }

    Group put(Group old, String name, boolean hide) {
        if (nameTaken(old, name) || name.isBlank()) throw new IllegalArgumentException("Category name");
        Group g = new Group(old == null ? nextGroup++ : old.id, name.strip(), hide);
        if (old == null) groups.add(g);
        else groups.set(groups.indexOf(old), g);
        return g;
    }

    void delete(Group g) {
        if (g.id == 0) return;
        groups.remove(g);
        marks.replaceAll(m -> m.group == g.id ? m.edit(m.name, 0, m.color, m.radius, m.hidden) : m);
    }

    static String blocks(long distance) { return distance + (distance == 1 ? " block" : " blocks"); }

    static String fileName(String world) {
        try {
            byte[] bytes = MessageDigest.getInstance("SHA-256").digest(world.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(bytes, 0, 16) + ".json";
        } catch (NoSuchAlgorithmException impossible) { throw new AssertionError(impossible); }
    }

    static Atlas load(Path file) throws IOException {
        if (Files.notExists(file)) return new Atlas();
        try {
            Atlas a = JSON.fromJson(Files.readString(file), Atlas.class);
            if (a == null || a.format != 1 || a.groups.isEmpty() || a.groups.getFirst().id != 0 ||
                a.nextMark < 1 || a.nextGroup < 1) throw new IOException("Invalid waypoint file");
            Set<Integer> ids = new HashSet<>();
            for (Group g : a.groups) {
                if (!ids.add(g.id) || g.id < 0 || g.id >= a.nextGroup || g.name.isBlank())
                    throw new IOException("Invalid category");
            }
            for (Mark m : a.marks) {
                if (!ids.contains(m.group) || m.dimension.isBlank() || m.name.isBlank() ||
                    m.radius < 2 || m.radius > 6 || !Double.isFinite(m.x+m.y+m.z))
                    throw new IOException("Invalid waypoint");
            }
            return a;
        } catch (RuntimeException e) { throw new IOException("Invalid waypoint file", e); }
    }

    void save(Path file) throws IOException {
        Files.createDirectories(file.getParent());
        Path tmp = Files.createTempFile(file.getParent(), "waypoints-", ".tmp");
        try {
            Files.writeString(tmp, JSON.toJson(this));
            try { Files.move(tmp, file, ATOMIC_MOVE, REPLACE_EXISTING); }
            catch (AtomicMoveNotSupportedException e) { Files.move(tmp, file, REPLACE_EXISTING); }
        } finally { Files.deleteIfExists(tmp); }
    }
}
