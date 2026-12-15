package dev.beacontrail;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.EditBox;

abstract class Ink {
    final int w, h;
    final Font font = Minecraft.getInstance().font;
    static final int WHITE = 0xfff0f8ff, MUTED = 0xffa3b5c9, MINT = 0xff60ecd0;
    static final int NIGHT = 0xff101722, PANEL = 0xff1c2939, LIGHT = 0xff2b3e54;
    static final int RED = 0xffff8f94, DEEP = 0xff08121b, LINE = 0xff344556;

    Ink(int w, int h) { this.w = w; this.h = h; }
    abstract void fill(int x1, int y1, int x2, int y2, int argb);
    abstract void text(String s, int x, int y, int argb);
    abstract void field(EditBox box, int mx, int my, float delta);
    abstract void clip(int x1, int y1, int x2, int y2);
    abstract void unclip();

    void rect(int x, int y, int width, int height, int color) {
        if (width>0 && height>0) fill(x, y, x+width, y+height, color);
    }

    void round(int x, int y, int width, int height, int color) {
        rect(x+2, y, width-4, 1, color);
        rect(x+1, y+1, width-2, 1, color);
        rect(x, y+2, width, height-4, color);
        rect(x+1, y+height-2, width-2, 1, color);
        rect(x+2, y+height-1, width-4, 1, color);
    }

    void disc(int x, int y, int r, int color) {
        for (int i = -r; i<=r; i++) {
            int a = (int)Math.sqrt((r+0.25)*(r+0.25)-i*i);
            rect(x-a, y+i, 2*a+1, 1, color);
        }
    }

    void marker(int x, int y, int radius, int rgb) {
        disc(x, y, radius+2, 0xb00a121e);
        disc(x, y, radius+1, 0xffecfaff);
        disc(x, y, radius, rgb);
    }

    void center(String s, int cx, int y, int color) {
        text(s, cx-font.width(s)/2, y, color);
    }

    String fit(String s, int width) {
        if (font.width(s) <= width) return s;
        return font.plainSubstrByWidth(s, Math.max(0, width-font.width("..."))) + "...";
    }

    static int blend(int a, int b, float f) {
        int rgb = 0xff000000;
        for (int shift = 0; shift<24; shift+=8) {
            int start = (a>>shift)&255, end = (b>>shift)&255;
            rgb |= Math.round(start+(end-start)*f)<<shift;
        }
        return rgb;
    }
}
