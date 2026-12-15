package dev.beacontrail;

import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import java.util.List;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.minecraft.network.chat.Component;
import static dev.beacontrail.Atlas.*;

final class WaypointCommands {
    private WaypointCommands() {}

    static void register(BeaconTrail mod) {
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, context) ->
            dispatcher.register(LiteralArgumentBuilder.<FabricClientCommandSource>literal("beacontrail")
                .then(operation(mod, true)).then(operation(mod, false))));
    }

    private static RequiredArgumentBuilder<FabricClientCommandSource,Double> axis(String name) {
        return RequiredArgumentBuilder.argument(name,
            DoubleArgumentType.doubleArg(-Coordinates.LIMIT, Coordinates.LIMIT));
    }

    private static LiteralArgumentBuilder<FabricClientCommandSource> operation(BeaconTrail mod, boolean add) {
        var z = axis("z").executes(ctx -> run(mod, ctx, add, ""));
        z.then(RequiredArgumentBuilder.<FabricClientCommandSource,String>argument("name", StringArgumentType.greedyString())
            .executes(ctx -> run(mod, ctx, add, StringArgumentType.getString(ctx,"name").strip())));
        return LiteralArgumentBuilder.<FabricClientCommandSource>literal(add ? "add" : "remove")
            .then(axis("x").then(axis("y").then(z)));
    }

    private static int error(FabricClientCommandSource source, String text) {
        source.sendError(Component.literal(text));
        return 0;
    }

    private static int run(BeaconTrail mod, CommandContext<FabricClientCommandSource> ctx,
                           boolean add, String name) {
        var source = ctx.getSource();
        var atlas = mod.atlas;
        if (atlas==null || source.getClient().level==null ||
            !source.getClient().level.dimension().identifier().toString().equals(mod.dimension))
            return error(source, "Waypoints are unavailable. Try again after your world loads.");
        var xyz = new Coordinates(DoubleArgumentType.getDouble(ctx,"x"), DoubleArgumentType.getDouble(ctx,"y"),
            DoubleArgumentType.getDouble(ctx,"z"));
        if (name.length()>MAX_NAME) return error(source,"Use a name up to "+MAX_NAME+" characters.");
        Projection point;
        if (add) {
            Mark m = atlas.draft(mod.dimension,xyz.x(),xyz.y(),xyz.z());
            if (!name.isEmpty()) m = m.edit(name,m.group(),m.color(),m.radius(),false);
            atlas.put(null,m);
            point = m.in(mod.dimension);
        } else {
            List<Projection> matches = atlas.at(xyz,mod.dimension).stream()
                .filter(p -> name.isEmpty() || p.source().name().equalsIgnoreCase(name)).toList();
            if (matches.isEmpty()) return error(source, "No matching waypoint at that block.");
            if (matches.size()>1) return error(source, "Several waypoints match. Add the name or use XYZ in the manager.");
            point = matches.getFirst();
            atlas.delete(point.source());
        }
        mod.save();
        if (mod.saveFailed) return error(source, "This change could not be saved to disk.");
        String action = add ? "Added " : "Removed ";
        String hint = add && atlas.group(point.source().group()).hidden() ? " (category hidden)" : "";
        source.sendFeedback(Component.literal(action+point.label(point.source().name())+
            " at "+point.coordinates()+hint));
        return 1;
    }
}
