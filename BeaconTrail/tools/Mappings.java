import java.nio.file.Path;
import java.util.Map;
import net.fabricmc.mappingio.MappingReader;
import net.fabricmc.mappingio.MappingWriter;
import net.fabricmc.mappingio.adapter.MappingNsRenamer;
import net.fabricmc.mappingio.adapter.MappingSourceNsSwitch;
import net.fabricmc.mappingio.format.MappingFormat;
import net.fabricmc.mappingio.tree.MemoryMappingTree;

/** Join Fabric intermediary and Mojang client names on their common obfuscated namespace. */
public class Mappings {
    public static void main(String[] args) throws Exception {
        MemoryMappingTree tree = new MemoryMappingTree();
        MappingReader.read(Path.of(args[0]), tree);
        MappingReader.read(Path.of(args[1]), MappingFormat.PROGUARD_FILE,
            new MappingSourceNsSwitch(new MappingNsRenamer(tree,
                Map.of("source", "named", "target", "official")), "target"));
        try (MappingWriter writer = MappingWriter.create(Path.of(args[2]), MappingFormat.TINY_2_FILE)) {
            tree.accept(writer);
        }
    }
}
