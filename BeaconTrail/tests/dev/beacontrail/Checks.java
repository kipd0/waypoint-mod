package dev.beacontrail;

import java.io.IOException;
import java.nio.file.Files;
import static dev.beacontrail.Atlas.*;
import static dev.beacontrail.Gesture.Action.*;

public class Checks {
    private static void coordinates() {
        assert Coordinates.parse("  10.5, 64, -8 ").equals(new Coordinates(10.5,64,-8));
        assert Coordinates.parse("-7  65  +20").equals(new Coordinates(-7,65,20));
        for (String bad : new String[]{"","1,2","1,2,3,4","NaN 2 3","1 Infinity 2","1,,2,3",
                 "5,6,7,", "30000001 0 0", "a b c"}) assert Coordinates.parse(bad)==null;

        Atlas a = new Atlas();
        var camp = a.draft(NETHER,30,64,-20);
        a.put(null,camp);
        var portal = a.draft(OVERWORLD,240.5,64,-159.5);
        var hidden = portal.edit("Portal",0,portal.color(),portal.radius(),true);
        a.put(null,hidden);
        a.put(null,a.draft("minecraft:the_end",240,64,-160));
        var block = Coordinates.parse("240 64 -160");
        var matches = a.at(block,OVERWORLD);
        assert matches.size()==2 && matches.get(0).source()==hidden && matches.get(1).source()==camp;
        assert a.at(Coordinates.parse("240 65 -160"),OVERWORLD).isEmpty();
        assert a.at(Coordinates.parse("240 64 -159"),OVERWORLD).isEmpty();
        assert a.at(Coordinates.parse("30 64 -20"),NETHER).size()==2;
        a.delete(matches.get(1).source());
        assert a.at(block,OVERWORLD).size()==1 && a.at(block,OVERWORLD).getFirst().source()==hidden;
        assert a.marks().size()==2 && a.at(block,"minecraft:the_end").size()==1;
    }

    public static void main(String[] args) throws Exception {
        coordinates();
        Gesture key = new Gesture();
        assert key.update(true, false, 0) == PLACE;
        assert key.update(true, true, 1) == NONE;
        assert key.update(false, false, 100_000_000) == PLACE;
        assert key.update(true, true, 200_000_000) == NONE;
        assert key.update(false, true, 550_000_000) == MANAGE;
        assert key.update(false, false, 560_000_000) == NONE;
        key.update(true, true, 600_000_000);
        key.reset();
        assert key.update(false, false, 700_000_000) == NONE;
        var dir = Files.createTempDirectory("beacontrail-test");
        var file = dir.resolve(Atlas.fileName("server/example"));
        assert !file.equals(dir.resolve(Atlas.fileName("save/example")));
        Atlas a = Atlas.load(file);
        var first = a.draft(OVERWORLD, -0.7, 63, 12000);
        a.put(null,first);
        var local = a.visibleIn(first, OVERWORLD);
        assert local.source()==first && local.label(first.name()).equals(first.name());
        assert local.distance(2.3, 67, 12000)==5;
        assert local.distance(-0.7, 63, 0)==12000;
        assert local.coordinates().startsWith("-1 ");
        var nether = a.visibleIn(first, NETHER);
        assert nether.x()==-0.7/8 && nether.y()==63 && nether.z()==1500;
        assert nether.distance(-0.7/8, 63, 0)==1500;
        assert nether.coordinates().equals("-1   63   1500");
        assert nether.label(first.name()).equals("[OW] Waypoint 1");
        assert a.visibleIn(first, "minecraft:the_end")==null;
        assert a.visibleIn(first, "custom:the_nether")==null;
        var end = a.draft("minecraft:the_end", 8, 100, -8);
        assert end.in(OVERWORLD)==null && end.in(NETHER)==null;
        assert end.in("minecraft:the_end").x()==8;
        for (int i=0; i<100; i++) {
            assert first.in(NETHER).equals(nether);
            assert first.in(OVERWORLD).equals(local);
        }
        assert a.marks().size()==1;
        var team = a.put(null, "Bases", false);
        var changed = first.edit("Café", team.id(), Atlas.COLORS[3], 6, false);
        a.put(first, changed);
        var duplicate = first.edit("Café", team.id(), Atlas.COLORS[3], 6, false);
        a.put(null, duplicate);
        a.delete(changed);
        assert a.marks().getFirst() == duplicate;
        var fortress = a.draft(NETHER, -3.25, 90.5, 4.125);
        a.put(null, fortress);
        var overworld = a.visibleIn(fortress, OVERWORLD);
        assert overworld.coordinates().equals("-26   90   33");
        assert overworld.y()==90.5 && overworld.distance(-26, 90.5, 33)==0;
        assert overworld.distance(-23, 94.5, 33)==5;
        assert overworld.label(fortress.name()).equals("[N] "+fortress.name());
        assert fortress.in(NETHER).scale()==1 && fortress.in("minecraft:the_end")==null;
        var renamed = overworld.source().edit("Fortress", 0, Atlas.COLORS[4], 5, false);
        a.put(overworld.source(), renamed);
        assert renamed.dimension().equals(NETHER) && renamed.x()==-3.25 && renamed.z()==4.125;
        assert renamed.in(OVERWORLD).x()==-26 && renamed.in(NETHER).x()==-3.25;
        var hidden = renamed.edit(renamed.name(), 0, renamed.color(), 5, true);
        assert a.visibleIn(hidden, NETHER)==null && a.visibleIn(hidden, OVERWORLD)==null;
        a.save(file);
        team = a.put(team, "Homes", true);
        assert a.nameTaken(null, "homes");
        a.save(file);
        Atlas b = Atlas.load(file);
        assert b.marks().equals(a.marks()) && b.marks().size()==2;
        var back = b.marks().get(1);
        assert b.visibleIn(back, OVERWORLD)==null && b.visibleIn(back, NETHER)==null;
        assert b.group(back.group()).name().equals("Homes");
        assert b.marks().getFirst().in(OVERWORLD).coordinates().equals("-26   90   33");
        assert b.marks().getFirst().in(NETHER).x()==-3.25;
        assert !Files.readString(file).contains("[OW]") && !Files.readString(file).contains("[N]");
        b.delete(b.group(team.id()));
        assert b.visibleIn(b.marks().get(1),OVERWORLD)!=null && b.marks().get(1).group()==0;
        assert b.visibleIn(b.marks().get(1),NETHER).z()==1500;
        Files.writeString(file,"{broken");
        try { Atlas.load(file); throw new AssertionError(); }
        catch (IOException expected) { assert Files.readString(file).equals("{broken"); }
        Files.delete(file);
        Files.delete(dir);
        System.out.println("XYZ lookup, two-way Nether conversion, gesture, distance, editing, category, filtering and storage tests passed.");
    }
}
