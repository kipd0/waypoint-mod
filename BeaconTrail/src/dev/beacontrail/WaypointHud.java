package dev.beacontrail;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3fc;
import static dev.beacontrail.Ink.*;

/** Project into the HUD, independently of chunk loading, fog, and depth testing. */
final class WaypointHud {
    private record Target(Atlas.Mark mark, String label, long distance, int x, int y, int edge) {}
    private record Label(int x, int y, int width) {
        boolean hits(Label other) {
            return x < other.x+other.width+2 && x+width+2 > other.x && Math.abs(y-other.y)<16;
        }
    }
    private final List<Target> targets = new ArrayList<>();
    private final List<Label> placed = new ArrayList<>();

    private static double dot(Vec3 delta, Vector3fc v) {
        return delta.x*v.x() + delta.y*v.y() + delta.z*v.z();
    }

    void draw(Minecraft mc, Ink g, Atlas atlas, String dimension) {
        Camera camera = Platform.camera(mc);
        if (!camera.isInitialized() || g.w < 100 || g.h < 100) return;
        targets.clear();
        placed.clear();
        int cx=g.w/2, cy=g.h/2;
        for (var mark : atlas.marks()) {
            Atlas.Projection point = atlas.visibleIn(mark, dimension);
            if (point == null) continue;
            long distance = BeaconTrail.distance(point);
            Vec3 pos = new Vec3(point.x(), point.y()+1.25, point.z());
            Vec3 delta = pos.subtract(camera.position());
            double front = dot(delta, camera.forwardVector());
            double dx, dy;
            if (distance <= 1) {
                dx = 0;
                dy = Math.min(42, cy-62);
            } else if (front > 0.01) {
                Vec3 screen = mc.gameRenderer.projectPointToScreen(pos);
                dx = screen.x * cx;
                dy = -screen.y * cy;
            } else {
                // Behind the camera, point toward the shorter horizontal turn.
                double side = -dot(delta, camera.leftVector());
                dx = side < 0 ? -g.w : g.w;
                dy = -dot(delta, camera.upVector()) * cy / Math.max(0.01, delta.length());
            }
            if (!Double.isFinite(dx+dy)) continue;
            double sx = Math.abs(dx) / (cx-17.0);
            double sy = Math.abs(dy) / (dy<0 ? cy-17.0 : Math.max(1,cy-59.0));
            double scale = Math.max(1.0, Math.max(sx,sy));
            int edge = scale == 1 ? 0 : sx >= sy ? (dx<0 ? -1 : 1) : (dy<0 ? -2 : 2);
            targets.add(new Target(mark, point.label(mark.name()), distance,
                cx+(int)Math.round(dx/scale), cy+(int)Math.round(dy/scale), edge));
        }
        targets.sort(Comparator.comparingLong(Target::distance));
        for (Target t : targets) label(g, t);
        for (Target t : targets.reversed()) {
            g.marker(t.x, t.y, t.mark.radius(), t.mark.color());
            if (t.edge != 0) arrow(g, t);
        }
    }

    private void label(Ink g, Target t) {
        String dist = Atlas.blocks(t.distance);
        String name = g.fit(t.label, Math.min(g.w/3, 120));
        int width = g.font.width(name)+g.font.width(dist)+21;
        int x = Math.clamp(t.x-width/2, 3, Math.max(3,g.w-width-3));
        int y0 = t.y-t.mark.radius()-20;
        int below = t.y+t.mark.radius()+7;
        for (int step=0; step < g.h/16+2; step++) {
            int y = step%2 == 0 ? y0-16*(step/2) : below+16*(step/2);
            if (y<4 || y+14>g.h-45) continue;
            Label label = new Label(x,y,width);
            if (intersects(label, t)) continue;
            placed.add(label);
            badge(g, x, y, name, dist, t.mark.color());
            return;
        }
    }

    private boolean intersects(Label label, Target own) {
        for (Label l : placed) if (l.hits(label)) return true;
        for (Target t : targets) {
            if (own == t) continue;
            int r = t.mark.radius()+3;
            if (t.x+r > label.x && t.x-r < label.x+label.width &&
                t.y+r > label.y && t.y-r < label.y+14) return true;
        }
        return false;
    }

    static void badge(Ink g, int x, int y, String name, String dist, int color) {
        int nw = g.font.width(name);
        int width = nw + g.font.width(dist)+21;
        g.round(x, y, width, 14, 0xde08121d);
        g.text(name, x+6, y+3, color);
        g.rect(x+nw+10, y+4, 1, 6, 0xff5d6c7b);
        g.text(dist, x+nw+15, y+3, WHITE);
    }

    private void arrow(Ink g, Target t) {
        int sign = Integer.signum(t.edge);
        for (int i=0; i<=3; i++) {
            int pos = sign*(t.mark.radius()+5+i);
            if (Math.abs(t.edge)==1) g.rect(t.x+pos, t.y-3+i, 1, 7-2*i, t.mark.color());
            else g.rect(t.x-3+i, t.y+pos, 7-2*i, 1, t.mark.color());
        }
    }
}
