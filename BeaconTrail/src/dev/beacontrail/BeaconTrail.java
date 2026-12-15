package dev.beacontrail;

import com.mojang.blaze3d.platform.InputConstants;
import java.io.IOException;
import java.nio.file.Path;
import java.util.Locale;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.storage.LevelResource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class BeaconTrail implements ClientModInitializer {
    private static final Logger LOG = LoggerFactory.getLogger("beacontrail");
    private final Gesture gesture = new Gesture();
    private final WaypointHud hud = new WaypointHud();
    private KeyMapping key;
    private ClientLevel level;
    private Path file;
    private String world;
    String dimension;
    Atlas atlas;
    boolean saveFailed;

    static Identifier id(String path) { return Identifier.fromNamespaceAndPath("beacontrail", path); }

    @Override public void onInitializeClient() {
        key = Platform.register(new KeyMapping("key.beacontrail.mark", InputConstants.KEY_V,
            KeyMapping.Category.register(id("main"))), this);
        ClientTickEvents.END_CLIENT_TICK.register(this::tick);
        WaypointCommands.register(this);
    }

    String keyLabel() { return key.getTranslatedKeyMessage().getString(); }

    private void switchLevel(Minecraft mc) {
        gesture.reset();
        if (mc.level == null || mc.player == null) {
            atlas = null;
            world = null;
            level = null;
            return;
        }
        String identity;
        if (mc.getSingleplayerServer() != null) {
            var root = mc.getSingleplayerServer().getWorldPath(LevelResource.ROOT).normalize();
            identity = "save/" + root.getFileName();
        } else if (mc.getCurrentServer() != null) {
            identity = "server/" + mc.getCurrentServer().ip.strip().toLowerCase(Locale.ROOT);
        } else {
            return; // Wait until the server identity is available.
        }
        level = mc.level;
        dimension = level.dimension().identifier().toString();
        if (identity.equals(world)) return;
        world = identity;
        file = FabricLoader.getInstance().getConfigDir().resolve("beacontrail").resolve(Atlas.fileName(world));
        saveFailed = false;
        try { atlas = Atlas.load(file); }
        catch (IOException e) {
            atlas = null; // Do not overwrite a damaged or newer file.
            LOG.error("Could not load {}", file, e);
        }
    }

    Atlas.Mark draft() {
        var p = Minecraft.getInstance().player;
        return atlas.draft(dimension, p.getX(), p.getY(), p.getZ());
    }

    static long distance(Atlas.Projection point) {
        var p = Minecraft.getInstance().player;
        return point.distance(p.getX(), p.getY(), p.getZ());
    }

    void save() {
        try {
            atlas.save(file);
            saveFailed = false;
        } catch (IOException e) {
            saveFailed = true;
            LOG.error("Could not save {}", file, e);
            Platform.message("Beacon Trail couldn't save. Check your config folder.");
        }
    }

    private void tick(Minecraft mc) {
        boolean press = false;
        while (key.consumeClick()) press = true;
        if (level != mc.level || (level != null && mc.player == null)) switchLevel(mc);
        if (level != mc.level || mc.player == null || level == null || !mc.isWindowActive() || Platform.busy(mc)) {
            gesture.reset();
            return;
        }
        if (atlas == null) {
            if (press) Platform.message("Beacon Trail couldn't load this file. See latest.log.");
            return;
        }
        switch (gesture.update(press, key.isDown(), System.nanoTime())) {
            case PLACE -> {
                var mark = draft();
                atlas.put(null, mark);
                save();
                if (!saveFailed) {
                    String hint = atlas.group(0).hidden() ? "Category hidden" : "Saved";
                    Platform.message(hint + "  " + mark.name() + "   ·   Hold " + keyLabel() + " to edit");
                }
            }
            case MANAGE -> Platform.open(mc, new WaypointScreen(this));
            case NONE -> {}
        }
    }

    void drawHud(Ink g) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null && mc.level == level && atlas != null && !Platform.busy(mc))
            hud.draw(mc, g, atlas, dimension);
    }
}
