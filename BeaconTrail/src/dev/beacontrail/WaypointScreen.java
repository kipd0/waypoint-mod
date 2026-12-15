package dev.beacontrail;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.*;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import static dev.beacontrail.Ink.*;
import static dev.beacontrail.Atlas.*;

final class WaypointScreen extends Platform {
    private enum Page { LIST, MARK, GROUP, COORDS, CONFIRM }
    private record Hit(int x, int y, int w, int h, Runnable click) {
        boolean contains(double px, double py) { return px>=x && px<x+w && py>=y && py<y+h; }
    }
    private final ArrayList<Hit> hits = new ArrayList<>();
    private final Map<String,Float> hover = new HashMap<>();
    private final BeaconTrail mod;
    private final Atlas atlas;
    private final String dimension;
    private Page page = Page.LIST;
    private Page beforeConfirm;
    private boolean categories, fromMark;
    private Mark editing, draft;
    private Group editingGroup;
    private EditBox name;
    private String pendingName, error = "";
    private String coordinateDimension, returnXYZ;
    private int matchIndex;
    private long start = System.nanoTime(), lastFrame = start;
    private float dt, scroll;
    private int targetScroll, maxScroll;
    private int left, top, w, h, mx, my;
    private static final int ROW = 35;

    WaypointScreen(BeaconTrail client) {
        mod = client;
        atlas = client.atlas;
        dimension = client.dimension;
    }

    @Override public boolean isPauseScreen() { return false; }

    @Override public void tick() {
        if (minecraft.player == null || atlas != mod.atlas || !dimension.equals(mod.dimension))
            super.onClose();
    }

    @Override protected void init() {
        if (name != null) input(name.getValue(), false);
    }

    private void input(String value, boolean select) {
        clearWidgets();
        boolean xyz = page==Page.COORDS;
        name = addWidget(new EditBox(font, 0, 0, 180, 12, Component.literal(xyz ? "Coordinates" : "Name")));
        name.setBordered(false);
        name.setMaxLength(xyz ? 96 : MAX_NAME);
        name.setTextColor(WHITE);
        name.setValue(value);
        name.setResponder(s -> {
            error = "";
            if (xyz) matchIndex = 0;
        });
        setInitialFocus(name);
        if (select) name.setHighlightPos(0);
    }

    private void go(Page to) {
        clearWidgets();
        name = null;
        error = "";
        page = to;
        start = System.nanoTime();
        hits.clear();
        hover.clear();
    }

    private void list(boolean groups, boolean reset) {
        categories = groups;
        if (reset) scroll = targetScroll = 0;
        go(Page.LIST);
    }

    private void edit(Mark m) {
        returnXYZ = null;
        editing = m;
        draft = m==null ? mod.draft() : m;
        go(Page.MARK);
        input(draft.name(), true);
    }

    private void coordinates() {
        coordinateDimension = dimension;
        matchIndex = 0;
        go(Page.COORDS);
        input(mod.draft().in(dimension).coordinates().replace("   ", " "), true);
    }

    private void addAtCoordinates() {
        Coordinates xyz = Coordinates.parse(name.getValue());
        if (xyz == null) {
            error = "Use three numbers within +/-30,000,000";
            return;
        }
        returnXYZ = name.getValue();
        editing = null;
        draft = atlas.draft(coordinateDimension, xyz.x(), xyz.y(), xyz.z());
        go(Page.MARK);
        input(draft.name(), true);
    }

    private void editGroup(Group group, boolean nested) {
        if (nested) pendingName = name.getValue();
        fromMark = nested;
        editingGroup = group;
        go(Page.GROUP);
        input(group == null ? "" : group.name(), true);
    }

    private void resumeMark() {
        go(Page.MARK);
        input(pendingName, false);
    }

    private void confirm() {
        pendingName = name.getValue();
        beforeConfirm = page;
        go(Page.CONFIRM);
    }

    private void delete() {
        if (beforeConfirm!=Page.GROUP) atlas.delete(editing);
        else atlas.delete(editingGroup);
        mod.save();
        list(categories, false);
    }

    private void selectGroup(int id) {
        draft = draft.edit(draft.name(), id, draft.color(), draft.radius(), draft.hidden());
    }

    private void cycle(int dir) {
        var all = atlas.groups();
        int i = all.indexOf(atlas.group(draft.group()));
        selectGroup(all.get(Math.floorMod(i+dir, all.size())).id());
    }

    private void save() {
        if (page==Page.COORDS) {
            addAtCoordinates();
            return;
        }
        String label = name.getValue().strip();
        if (label.isBlank()) {
            error = "Enter a name";
            return;
        }
        if (page==Page.MARK) {
            atlas.put(editing, draft.edit(label, draft.group(), draft.color(), draft.radius(), draft.hidden()));
            mod.save();
            list(false, editing == null);
        } else if (page==Page.GROUP) {
            if (atlas.nameTaken(editingGroup, label)) {
                error = "Name already in use";
                return;
            }
            Group saved = atlas.put(editingGroup, label, editingGroup != null && editingGroup.hidden());
            mod.save();
            if (fromMark) {
                selectGroup(saved.id());
                resumeMark();
            } else {
                if (editingGroup==null) targetScroll = Integer.MAX_VALUE;
                list(true, false);
            }
        }
    }

    @Override public void onClose() {
        switch (page) {
            case LIST -> super.onClose();
            case COORDS -> list(false, false);
            case MARK -> {
                if (returnXYZ == null) list(false, false);
                else {
                    go(Page.COORDS);
                    input(returnXYZ, false);
                }
            }
            case GROUP -> {
                if (fromMark) resumeMark();
                else list(true, false);
            }
            case CONFIRM -> {
                go(beforeConfirm);
                input(pendingName, false);
            }
        }
    }

    @Override public boolean keyPressed(KeyEvent event) {
        if (event.key()==InputConstants.KEY_ESCAPE) {
            onClose();
            return true;
        }
        if (name != null && (event.key()==InputConstants.KEY_RETURN || event.key()==InputConstants.KEY_NUMPADENTER)) {
            save();
            return true;
        }
        return super.keyPressed(event);
    }

    @Override public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (event.button()==InputConstants.MOUSE_BUTTON_LEFT) {
            for (Hit hit : hits.reversed()) {
                if (hit.contains(event.x(), event.y())) {
                    hit.click.run();
                    return true;
                }
            }
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
        if (page!=Page.LIST) return false;
        targetScroll = Math.clamp(targetScroll - (int)Math.round(vertical*ROW), 0, maxScroll);
        return true;
    }

    private float hit(String key, int x, int y, int width, int height, Runnable action) {
        Hit hit = new Hit(x,y,width,height,action);
        hits.add(hit);
        float a = hover.getOrDefault(key, 0f);
        a += ((hit.contains(mx,my) ? 1 : 0)-a)*dt;
        hover.put(key,a);
        return a;
    }

    private void button(Ink g, String label, int x, int y, int width, int height, int color, Runnable action) {
        float a = hit(label+x, x,y,width,height, action);
        boolean primary = color==MINT;
        int fill = primary ? blend(MINT,0xffadf9e8,a)
            : color==RED ? blend(0xff39242c,0xff68333e,a) : blend(PANEL,LIGHT,a);
        g.round(x,y,width,height,fill);
        g.center(label, x+width/2, y+(height-8)/2, primary ? DEEP : color);
    }

    @Override void paint(Ink g, int mouseX, int mouseY, float delta) {
        if (minecraft.player == null || mod.atlas != atlas) return;
        long now = System.nanoTime();
        dt = (float)(1-Math.exp(-Math.max(0, now-lastFrame)*0.000000022));
        lastFrame = now;
        float progress = Math.min(1, (now-start)/155_000_000f);
        mx = mouseX;
        my = mouseY;
        hits.clear();
        w = Math.min(width-12, page==Page.LIST ? 368 : 328);
        h = switch(page) {
            case LIST -> Math.min(height-12, 284);
            case MARK -> 226;
            case GROUP -> 146;
            case COORDS -> 194;
            case CONFIRM -> 126;
        };
        left = (width-w)/2;
        top = (height-h)/2+(int)(6*Math.pow(1-progress,3));
        g.rect(0,0,width,height,0x97040a13);
        g.round(left-3,top-2,w+6,h+7,0x42000000);
        g.round(left-1,top-1,w+2,h+2,LINE);
        g.round(left,top,w,h,NIGHT);
        switch (page) {
            case LIST -> library(g);
            case MARK -> markEditor(g,delta);
            case GROUP -> groupEditor(g,delta);
            case COORDS -> coordinateEditor(g,delta);
            case CONFIRM -> confirmation(g);
        }
    }

    private void header(Ink g, String title) {
        int x=left+20, y=top+17;
        g.disc(x,y,8,MINT);
        g.disc(x,y,6,NIGHT);
        g.disc(x,y,3,MINT);
        g.rect(x-1,y+6,3,4,MINT);
        g.text(title, x+16, y-4, WHITE);
        button(g,"x",left+w-30,top+8,19,18,MUTED,this::onClose);
        g.rect(left+1,top+34,w-2,1,LINE);
    }

    private void library(Ink g) {
        header(g, "Beacon Trail");
        String raw = dimension.substring(dimension.indexOf(':')+1).replace('_',' ');
        String dim = NETHER.equals(dimension) ? "Nether" :
            g.fit(Character.toUpperCase(raw.charAt(0))+raw.substring(1), w-158);
        g.text(dim, left+w-41-font.width(dim), top+13, MUTED);
        int x=left+12, y=top+43;
        List<Projection> marks = atlas.marks().stream().map(m -> m.in(dimension))
            .filter(Objects::nonNull).toList();
        var groups = atlas.groups();
        int count = categories ? groups.size() : marks.size();
        tab(g, "Waypoints", marks.size(), false, x,y);
        tab(g, "Categories", groups.size(), true, x+94,y);
        if (categories) {
            button(g,"+ Category",left+w-92,y-1,80,20,MINT,() -> editGroup(null,false));
        } else {
            int bw = Math.min(80,w-250);
            button(g,"XYZ",left+w-54-bw,y-1,37,20,WHITE,this::coordinates);
            button(g,bw<73 ? "+ Here" : "+ Mark here",left+w-12-bw,y-1,bw,20,MINT,() -> edit(null));
        }
        int first=top+70, bottom=top+h-30, range=bottom-first;
        maxScroll = Math.max(0, count*ROW-range-3);
        targetScroll = Math.clamp(targetScroll,0,maxScroll);
        scroll += (targetScroll-scroll)*dt;
        scroll = Math.clamp(scroll,0,maxScroll);
        if (count==0) {
            int cy = first+range/2;
            g.marker(left+w/2,cy-23,6,MINT);
            g.center("Mark your first spot",left+w/2,cy-3,WHITE);
            g.center(g.fit("Tap "+mod.keyLabel()+" in game or choose Mark here.", w-30), left+w/2,cy+13,MUTED);
        }
        g.clip(x,first,left+w-10,bottom);
        for (int i=(int)scroll/ROW; i<count; i++) {
            int ry = first+i*ROW-Math.round(scroll);
            if (ry>=bottom) break;
            int rw = w-24-(maxScroll>0 ? 5 : 0);
            int y1 = Math.max(ry, first), visible = Math.min(ry+32,bottom)-y1;
            if (visible<=0) continue;
            if (categories) {
                Group group = groups.get(i);
                long n = atlas.marks().stream().filter(m -> m.group()==group.id()).count();
                row(g, x,ry,rw,y1,visible, i, group.name(), n+(n==1 ? " waypoint" : " waypoints")+
                    (group.id()==0 ? "   ·   Default" : ""), "", MINT, group.hidden(),
                    () -> editGroup(group,false), () -> {
                        atlas.put(group,group.name(),!group.hidden());
                        mod.save();
                    });
            } else {
                Projection point = marks.get(i);
                Mark m = point.source();
                Group group=atlas.group(m.group());
                String desc=g.fit(group.name(),80)+(group.hidden() ? " (hidden)" : "")+"   ·   "+point.coordinates();
                row(g, x,ry,rw,y1,visible, i, point.label(m.name()), desc, blocks(BeaconTrail.distance(point)),
                    m.color(), m.hidden(), () -> edit(m), () -> {
                        atlas.put(m,m.edit(m.name(),m.group(),m.color(),m.radius(),!m.hidden()));
                        mod.save();
                    });
            }
        }
        g.unclip();
        if (maxScroll>0) {
            int bar = Math.max(13,range*range/(range+maxScroll));
            g.rect(left+w-12, first,2,range,LINE);
            g.rect(left+w-12, first+Math.round(scroll/maxScroll*(range-bar)),2,bar,MINT);
        }
        g.rect(left+1,bottom+4,w-2,1,LINE);
        String note = categories ? "Click a category to rename it" : "Click a waypoint to edit";
        if (mod.saveFailed) note = "Save failed. Check latest.log";
        g.text(note,x,bottom+13,mod.saveFailed ? RED : MUTED);
        if (maxScroll>0) {
            button(g,"<", left+w-56,bottom+8,20,18,WHITE,() -> targetScroll-=range);
            button(g,">", left+w-32,bottom+8,20,18,WHITE,() -> targetScroll+=range);
        } else {
            String hint = g.fit("Hold "+mod.keyLabel()+" to open",w-194);
            g.text(hint,left+w-12-font.width(hint),bottom+13,MUTED);
        }
    }

    private void tab(Ink g, String label, int count, boolean group, int x, int y) {
        boolean active = categories==group;
        float a=hit(label,x,y,90,20,() -> list(group,true));
        g.text(label,x+2,y+5,active ? MINT : blend(MUTED,WHITE,a));
        String value=count>99 ? "99+" : Integer.toString(count);
        g.round(x+62,y+2,23,14,active ? 0xff18433f : PANEL);
        g.center(value,x+73,y+5,active ? MINT : MUTED);
        if (active) g.rect(x,y+19,86,2,MINT);
    }

    private void row(Ink g, int x, int y, int width, int hy, int hh, int index, String label,
                     String sub, String distance, int color, boolean hidden, Runnable edit, Runnable toggle) {
        float a = hit("row"+index,x,hy,width,hh,edit);
        g.round(x,y,width,32,blend(PANEL,LIGHT,a));
        int end=x+width;
        if (categories) {
            g.round(x+9,y+11,9,7,hidden ? MUTED : MINT);
            g.round(x+9,y+13,15,9,hidden ? MUTED : MINT);
            g.rect(x+10,y+15,13,1,0xff236b68);
        } else g.marker(x+16,y+16,4,hidden ? MUTED : color);
        int textEnd=end-54-font.width(distance);
        g.text(g.fit(label,textEnd-x-34),x+32,y+6,hidden ? MUTED : WHITE);
        g.text(g.fit(sub,width-89), x+32,y+18, MUTED);
        if (!distance.isEmpty()) g.text(distance,textEnd,y+6,hidden ? MUTED : color);
        float t = hit("toggle"+index, end-45,hy,45,hh,toggle);
        g.round(end-38,y+9,27,14,hidden ? blend(LINE,0xff627385,t) : blend(0xff247b70,0xff2b9a89,t));
        g.disc(end-(hidden ? 31:18), y+16,4, hidden ? MUTED : MINT);
    }

    private void textField(Ink g, int x, int y, int width, float delta) {
        String title = page==Page.COORDS ? "X   Y   Z" : "Name";
        g.text(error.isEmpty() ? title : error,x,y,error.isEmpty() ? MUTED : RED);
        g.round(x,y+12,width,22,name.isFocused() ? MINT : LINE);
        g.round(x+1,y+13,width-2,20,DEEP);
        name.setWidth(width-14);
        name.setX(x+7);
        name.setY(y+19);
        g.field(name,mx,my,delta);
    }

    private void markEditor(Ink g, float delta) {
        header(g, editing==null ? "New waypoint" : "Edit waypoint");
        Projection point = draft.in(dimension);
        if (point.scale()!=1) {
            String origin = OVERWORLD.equals(draft.dimension()) ? "From Overworld" : "From Nether";
            g.text(origin, left+w-41-font.width(origin), top+13, MUTED);
        }
        int x=left+13, right=left+w-13, y=top;
        int controls=x+61, span=right-controls;
        int inputW = (w-32)/2;
        textField(g,x, y+44,inputW,delta);
        int previewX=x+inputW+8, previewWidth=right-previewX;
        g.round(previewX,y+43,previewWidth,36,PANEL);
        String dist = blocks(BeaconTrail.distance(point));
        String label = g.fit(point.label(name.getValue().isBlank() ? "Waypoint" : name.getValue()),
            previewWidth-font.width(dist)-28);
        int total = font.width(label)+font.width(dist)+21;
        g.marker(previewX+previewWidth/2,y+69,draft.radius(),draft.color());
        WaypointHud.badge(g, previewX+(previewWidth-total)/2,y+46,label,dist,draft.color());

        g.text("Category",x,y+94,MUTED);
        button(g,"<",controls,y+88,20,20,WHITE,() -> cycle(-1));
        button(g,">",right-45,y+88,20,20,WHITE,() -> cycle(1));
        button(g,"+",right-20,y+88,20,20,MINT,() -> editGroup(null,true));
        Group group = atlas.group(draft.group());
        button(g,g.fit(group.name()+(group.hidden() ? " (hidden)" : ""),span-82),
            controls+23,y+88,span-71,20,WHITE,() -> cycle(1));

        g.text("Color",x,y+124,MUTED);
        for (int i=0; i<COLORS.length; i++) {
            int c = COLORS[i], px=controls+10+(span-20)*i/(COLORS.length-1), py=y+127;
            float a=hit("color"+i,px-9,py-10,19,21,
                () -> draft=draft.edit(draft.name(), draft.group(), c, draft.radius(), draft.hidden()));
            if (c==draft.color()) {
                g.disc(px,py,9,WHITE);
                g.disc(px,py,8,NIGHT);
            }
            g.disc(px,py,6+Math.round(a),c);
        }
        g.text("Dot size",x,y+153,MUTED);
        for (int i=0; i<5; i++) {
            int radius = i+2;
            int px=controls+span*i/5, width=span*(i+1)/5-span*i/5-3;
            float a=hit("size"+i,px,y+146,width,22,
                () -> draft=draft.edit(draft.name(),draft.group(),draft.color(),radius,draft.hidden()));
            boolean selected = draft.radius()==radius;
            g.round(px,y+146,width,22,selected ? 0xff234944 : blend(PANEL,LIGHT,a));
            g.disc(px+width/2,y+157,radius, selected ? MINT : MUTED);
            if (selected) g.rect(px+4,y+166,width-8,2,MINT);
        }
        g.text("XYZ   "+point.coordinates(),x,y+178,MUTED);
        actions(g, editing!=null);
    }

    private void groupEditor(Ink g, float delta) {
        header(g, editingGroup==null ? "New category" : "Rename category");
        textField(g,left+14,top+45,w-28,delta);
        String hint = fromMark ? "Save to assign this category to your waypoint." :
            "Categories are shared across this world's dimensions.";
        g.text(g.fit(hint,w-28),left+14,top+90,MUTED);
        actions(g, editingGroup!=null && editingGroup.id()!=0);
    }

    private void coordinateEditor(Ink g, float delta) {
        header(g,"Coordinates");
        int x=left+14, r=left+w-14;
        if (OVERWORLD.equals(dimension) || NETHER.equals(dimension)) {
            boolean ow = OVERWORLD.equals(coordinateDimension);
            button(g,ow ? "Overworld  >" : "Nether  >",r-116,top+8,91,18,WHITE,() -> {
                coordinateDimension = ow ? NETHER : OVERWORLD;
                matchIndex = 0;
            });
        }
        textField(g,x,top+44,w-28,delta);
        g.text("Type or paste XYZ with spaces or commas",x,top+84,MUTED);
        Coordinates xyz = Coordinates.parse(name.getValue());
        List<Projection> matches = xyz==null ? List.of() : atlas.at(xyz,coordinateDimension);
        int y=top+103;
        g.round(x,y,w-28,45,PANEL);
        if (matches.isEmpty()) {
            g.center(xyz==null ? "Enter a valid position" : "No waypoint on this block",
                left+w/2,y+19,MUTED);
        } else {
            matchIndex = Math.floorMod(matchIndex,matches.size());
            Projection p=matches.get(matchIndex);
            Mark m=p.source();
            g.marker(x+15,y+22,4,m.color());
            g.text(g.fit(p.label(m.name()),w-157),x+31,y+11,WHITE);
            g.text(g.fit(atlas.group(m.group()).name(),w-157),x+31,y+26,MUTED);
            if (matches.size()>1) {
                g.center((matchIndex+1)+" / "+matches.size(),r-37,y+6,MUTED);
                button(g,"<",r-65,y+20,25,18,WHITE,() -> matchIndex--);
                button(g,">",r-34,y+20,25,18,WHITE,() -> matchIndex++);
            }
            button(g,"Remove",x,top+h-32,64,20,RED,() -> {
                editing=m;
                confirm();
            });
        }
        button(g,"Cancel",r-163,top+h-32,59,20,WHITE,this::onClose);
        button(g,"+ Add waypoint",r-98,top+h-32,98,20,MINT,this::addAtCoordinates);
    }

    private void actions(Ink g, boolean removable) {
        int y = top+h-30;
        if (removable) button(g,"Delete",left+13,y,62,20,RED,this::confirm);
        button(g,"Cancel",left+w-152,y,64,20,WHITE,this::onClose);
        button(g,"Save",left+w-82,y,69,20,MINT,this::save);
    }

    private void confirmation(Ink g) {
        boolean mark = beforeConfirm!=Page.GROUP;
        header(g,mark ? "Delete waypoint?" : "Delete category?");
        g.text(g.fit(mark ? editing.name() : editingGroup.name(),w-28),left+14,top+47,WHITE);
        String hint = mark ? ((OVERWORLD.equals(dimension) || NETHER.equals(dimension))
            ? "This removes the waypoint in both dimensions." : "This removes the waypoint from this world.") :
            "Waypoints move to " + atlas.group(0).name() + ".";
        g.text(g.fit(hint,w-28),left+14,top+64,MUTED);
        button(g,"Cancel",left+w-152,top+h-32,64,20,WHITE,this::onClose);
        button(g,"Delete",left+w-82,top+h-32,69,20,RED,this::delete);
    }
}
