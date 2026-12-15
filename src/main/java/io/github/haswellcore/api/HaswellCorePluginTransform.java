package io.github.haswellcore.api;

import org.bukkit.plugin.Plugin;

import java.util.List;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;

public class HaswellCorePluginTransform {
    // Plugin classes can load on multiple threads while transformers are registered or removed
    // by lifecycle hooks. Copy-on-write keeps each transformation on a stable snapshot.
    private static final List<IPluginClassTransformer> transformers = new CopyOnWriteArrayList<>();

    public static byte[] transform(String name, String transformedName, byte[] basicClass, Plugin plugin) {
        byte[] result = basicClass;
        for(IPluginClassTransformer transformer : transformers) {
            byte[] bytes = transformer.transform(name, transformedName, result, plugin);
            if(bytes != null) {
                result = bytes;
            }
        }
        return result;
    }

    public static void register(IPluginClassTransformer transformer) {
        transformers.add(Objects.requireNonNull(transformer, "transformer"));
    }

    public static void unregister(IPluginClassTransformer transformer) {
        transformers.remove(transformer);
    }

    @FunctionalInterface
    public interface IPluginClassTransformer {
        byte[] transform(String name, String transformedName, byte[] basicClass, Plugin plugin);
    }
}
