package dev.beacontrail;

import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.Camera;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

abstract class Platform extends Screen {
    Platform() { super(Component.literal("Beacon Trail")); }

    static KeyMapping register(KeyMapping key, BeaconTrail client) {
        HudElementRegistry.attachElementBefore(VanillaHudElements.CROSSHAIR,
            BeaconTrail.id("markers"), (gfx, delta) -> client.drawHud(new Canvas(gfx)));
        return KeyBindingHelper.registerKeyBinding(key);
    }

    static Camera camera(Minecraft mc) { return mc.gameRenderer.getMainCamera(); }
    static boolean busy(Minecraft mc) { return mc.screen != null || mc.getOverlay() != null; }
    static void open(Minecraft mc, Screen screen) { mc.setScreen(screen); }

    static void message(String message) {
        Minecraft.getInstance().gui.setOverlayMessage(Component.literal(message), false);
    }

    @Override public final void render(GuiGraphics g, int x, int y, float delta) {
        paint(new Canvas(g), x, y, delta);
    }

    abstract void paint(Ink g, int mx, int my, float delta);

    private static final class Canvas extends Ink {
        private final GuiGraphics gfx;

        Canvas(GuiGraphics gfx) {
            super(gfx.guiWidth(), gfx.guiHeight());
            this.gfx = gfx;
        }

        void fill(int x1, int y1, int x2, int y2, int argb) { gfx.fill(x1, y1, x2, y2, argb); }
        void text(String s, int x, int y, int argb) { gfx.drawString(font, s, x, y, argb, false); }
        void field(EditBox box, int mx, int my, float delta) { box.render(gfx, mx, my, delta); }
        void clip(int x1, int y1, int x2, int y2) { gfx.enableScissor(x1, y1, x2, y2); }
        void unclip() { gfx.disableScissor(); }
    }
}
