import com.sk89q.worldguard.bukkit.cause.Cause;
import com.sk89q.worldguard.bukkit.event.DelegateEvent;
import com.sk89q.worldguard.bukkit.event.block.BreakBlockEvent;
import io.github.haswellcore.HaswellCoreConfigs;
import io.github.haswellcore.HaswellCoreModContainer;
import io.github.haswellcore.JulLogManager;
import io.github.haswellcore.api.HaswellCoreModPlugin;
import io.github.haswellcore.api.HaswellCoreProtection;
import io.github.haswellcore.api.HaswellCorePluginTransform;
import io.github.haswellcore.asm.SafeAsmClassWriter;
import io.github.haswellcore.bootstrap.HaswellCoreConsoleStream;
import io.github.haswellcore.bootstrap.HaswellCoreMetadata;
import io.github.haswellcore.bootstrap.HaswellCoreServerMainHook;
import io.github.haswellcore.bootstrap.HaswellCoreRuntimeCompat;
import io.github.haswellcore.bootstrap.LibraryManager;
import io.github.haswellcore.util.HaswellCoreLang;
import io.github.haswellcore.util.ChunkKeySet;
import io.github.haswellcore.util.HaswellCoreFiles;
import io.github.haswellcore.util.HashedArrayList;
import io.github.haswellcore.util.HaswellCoreTracingLoggerOutputStream;
import io.github.haswellcore.util.ItemUtil;
import io.github.haswellcore.util.SnapshotIteratingArrayList;
import net.minecraft.entity.player.InventoryPlayer;
import net.minecraft.launchwrapper.Launch;
import net.minecraft.launchwrapper.LaunchClassLoader;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.ChunkCoordIntPair;
import net.minecraftforge.cauldron.CauldronHooks;
import net.minecraftforge.cauldron.CauldronUtils;
import net.minecraftforge.cauldron.api.WeightedRandomFishable;
import net.minecraftforge.cauldron.command.CauldronCommand;
import net.minecraftforge.cauldron.command.SushchestvoCommand;
import net.minecraftforge.cauldron.command.TileEntityCommand;
import net.minecraftforge.cauldron.configuration.CauldronConfig;
import net.minecraftforge.cauldron.configuration.ConfigBase;
import net.minecraftforge.cauldron.configuration.IntSetting;
import net.minecraftforge.cauldron.configuration.Setting;
import net.minecraftforge.cauldron.apiimpl.inventory.OreDictionaryInterface;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Server;
import org.bukkit.command.CommandSender;
import org.bukkit.command.SimpleCommandMap;
import org.bukkit.conversations.ConversationCanceller;
import org.bukkit.conversations.ManuallyAbandonedConversationCanceller;
import org.bukkit.craftbukkit.v1_7_R4.inventory.CraftInventoryPlayer;
import org.bukkit.craftbukkit.v1_7_R4.util.LongHash;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.EventExecutor;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.PluginManager;
import org.bukkit.plugin.RegisteredListener;
import org.bukkit.plugin.ServicesManager;
import org.bukkit.plugin.SimplePluginManager;
import org.bukkit.plugin.java.JavaPluginLoader;
import org.bukkit.plugin.messaging.Messenger;
import org.bukkit.scheduler.BukkitScheduler;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Array;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import java.util.logging.Logger;

import javax.tools.JavaCompiler;
import javax.tools.ToolProvider;

/** Regression checks for previously identified core/API correctness defects. Run against the built server jar. */
public final class HaswellCoreCodeRegressionSelfTest {
    private static int failures;
    private static final java.util.List<String> failedChecks = new java.util.ArrayList<String>();

    public static void main(String[] args) throws Exception {
        testSnapshotPreservesNullElements();
        testHashedArrayListNestedSubLists();
        testNbtArrayMarkers();
        testItemUtilHandlesEmptyStacks();
        testLocaleNeutralCaseHandling();
        testWindowsRestartCommandPreservesPathArguments();
        testArrayCommonSuperTypes();
        testDamageCacheSeparatesWorlds();
        testLoaderFixResolvesOverloadedMethods();
        testJavaMajorVersionParsing();
        testBootstrapPropertiesPreserveJvmOverrides();
        testInjectPropertiesResolveBesideServerJar();
        testLocalizationDirectoryResolution();
        testChunkDumpUsesFloorBasedChunkCoordinates();
        testDumpFileNamesDoNotCollideWithinOneSecond();
        testCollisionWarningCacheIsBounded();
        testConfigSaveStagesBeforeReplacing();
        testForgeConfigReplacementPreservesOldFileOnFailure();
        testUsernameCacheSaveStagesBeforeReplacing();
        testFileUtilCopyCompletesAndPreservesContents();
        testBukkitYamlSaveStagesBeforeReplacing();
        testBukkitPluginResourceSaveIsAtomic();
        testLibraryChecksumWriteIsAtomic();
        testCoFHProbeUsesForgeRuntimeMode();
        testNeiLoginStateRecoversMissingPlayerSave();
        testCauldronEnvironmentModeUsesForgeDecision();
        testServerIconResolvesBesideServerJar();
        testWorldTickCachesAreClearedOnUnload();
        testChunkKeySetPreservesVanillaSetContract();
        testVersionInfoResourceExtraction();
        testWorldGuardReloadAndRegistrationDispatch();
        testWorldGuardBridgeUsesPluginClassLoader();
        testProtectionChecksGateOffThreadCalls();
        testDummyPluginLoaderReturnsEmptyListenerMap();
        testModPluginSaveResourcePreservesTargetsOnFailure();
        testModPluginLateServerAndDisableCleanup();
        testModPluginDataFolderTracksLateServerOptions();
        testCopyResourceCreatesParentDirectories();
        testTracingLoggerHandlesShortStacks();
        testConsoleStreamWriteContract();
        testPluginTransformRegistrationCanRaceClassLoading();
        testFishingDamageFractionIsStored();
        testTickCachesSeparateWorlds();
        testBoundingBoxSizeDoesNotOverflow();
        testWorldMigrationStagesMetadataBeforeMove();
        testJulMessageFormatting();
        testPlayerInventoryArmorContentsReplacement();
        testManuallyAbandonedConversationCanceller();
        testConfigCommandPreservesSettingTypes();
        testCommandTabCompletionStopsAfterValue();
        testOreDefinitionsAreDefensiveCopies();
        testNumberConversionsCheckFinite();
        testClassLoaderOfUsesNamedPluginAsParent();

        if (failures > 0) {
            System.err.println("HaswellCoreCodeRegressionSelfTest: " + failures + " failure(s): " + failedChecks);
            System.exit(1);
        }
        System.out.println("HaswellCoreCodeRegressionSelfTest: all 53 groups passed");
    }

    private static void testSnapshotPreservesNullElements() {
        SnapshotIteratingArrayList<String> list = new SnapshotIteratingArrayList<String>();
        list.add("before");
        list.add(null);
        list.add("after");

        Iterator<String> iterator = list.iterator();
        checkEquals("snapshot iterator keeps the first item", "before", iterator.next());
        check("snapshot iterator preserves a real null element", iterator.hasNext() && iterator.next() == null);
        checkEquals("snapshot iterator keeps elements after null", "after", iterator.next());
        check("snapshot iterator finishes at the expected size", !iterator.hasNext());

        final int[] snapshotCount = new int[1];
        final boolean[] snapshotSawNull = new boolean[1];
        list.spliterator().forEachRemaining(new java.util.function.Consumer<String>() {
            @Override
            public void accept(String value) {
                if (snapshotCount[0] == 1) {
                    snapshotSawNull[0] = value == null;
                }
                snapshotCount[0]++;
            }
        });
        check("snapshot spliterator preserves null and surrounding entries",
                snapshotCount[0] == 3 && snapshotSawNull[0]);

        boolean nullActionRejected = false;
        try {
            new SnapshotIteratingArrayList<String>().forEach(null);
        } catch (NullPointerException expected) {
            nullActionRejected = true;
        }
        check("snapshot forEach rejects a null action even when the list is empty", nullActionRejected);
        testSnapshotRemoveTargetsExactEqualElement();
    }

    private static void testSnapshotRemoveTargetsExactEqualElement() {
        SnapshotIteratingArrayList<EqualValue> list = new SnapshotIteratingArrayList<EqualValue>();
        EqualValue first = new EqualValue("same");
        EqualValue second = new EqualValue("same");
        list.add(first);
        list.add(second);

        java.util.ListIterator<EqualValue> iterator = list.listIterator();
        iterator.next();
        iterator.next();
        iterator.remove();
        check("snapshot ListIterator removes the returned duplicate, not the first equal value",
                list.size() == 1 && list.get(0) == first);

        SnapshotIteratingArrayList<String> reverse = new SnapshotIteratingArrayList<String>();
        reverse.add("first");
        reverse.add("last");
        java.util.ListIterator<String> reverseIterator = reverse.listIterator(reverse.size());
        checkEquals("snapshot reverse iterator returns the final item", "last", reverseIterator.previous());
        reverseIterator.remove();
        check("snapshot reverse remove does not expose the removed item again",
                reverse.equals(java.util.Collections.singletonList("first"))
                        && !reverseIterator.hasNext() && reverseIterator.nextIndex() == 1
                        && reverseIterator.previousIndex() == 0
                        && "first".equals(reverseIterator.previous()));
    }

    private static void testHashedArrayListNestedSubLists() {
        HashedArrayList<String> iteratorList = new HashedArrayList<String>();
        iteratorList.addAll(java.util.Arrays.asList("left", "right"));
        iteratorList.listIterator(1).add("middle");
        check("root listIterator add updates list and uniqueness set",
                iteratorList.equals(java.util.Arrays.asList("left", "middle", "right"))
                        && iteratorList.contains("middle"));

        HashedArrayList<String> iteratorSetList = new HashedArrayList<String>();
        iteratorSetList.addAll(java.util.Arrays.asList("left", "right"));
        java.util.ListIterator<String> iteratorSet = iteratorSetList.listIterator();
        iteratorSet.next();
        iteratorSet.set("right"); // duplicate replacement is rejected without changing the index
        check("root listIterator rejected duplicate set preserves uniqueness index",
                iteratorSetList.equals(java.util.Arrays.asList("left", "right"))
                        && iteratorSetList.contains("left") && iteratorSetList.contains("right")
                        && !iteratorSetList.add("left") && iteratorSetList.size() == 2);

        HashedArrayList<String> subListSetRoot = new HashedArrayList<String>();
        subListSetRoot.addAll(java.util.Arrays.asList("left", "right", "outside"));
        java.util.ListIterator<String> subListSet = subListSetRoot.subList(0, 2).listIterator();
        subListSet.next();
        subListSet.set("right"); // the view delegates the same rejected replacement to the root
        check("subList listIterator rejected duplicate set preserves uniqueness index",
                subListSetRoot.equals(java.util.Arrays.asList("left", "right", "outside"))
                        && subListSetRoot.contains("left") && subListSetRoot.contains("right")
                        && !subListSetRoot.add("left") && subListSetRoot.size() == 3);

        HashedArrayList<String> root = new HashedArrayList<String>();
        root.addAll(java.util.Arrays.asList("a", "b", "c", "d"));
        java.util.List<String> outer = root.subList(1, 4);
        java.util.List<String> inner = outer.subList(1, 2);

        inner.add(1, "x");
        check("nested subList add updates the parent view length and contents",
                outer.equals(java.util.Arrays.asList("b", "c", "x", "d"))
                        && outer.size() == 4 && root.equals(java.util.Arrays.asList("a", "b", "c", "x", "d")));

        java.util.List<String> deep = outer.subList(1, 3);
        java.util.ListIterator<String> iterator = deep.listIterator();
        iterator.next();
        iterator.add("y");
        check("nested subList iterator add updates every ancestor",
                outer.equals(java.util.Arrays.asList("b", "c", "y", "x", "d"))
                        && deep.equals(java.util.Arrays.asList("c", "y", "x")));

        deep.remove(0);
        check("nested subList remove keeps parent views usable",
                outer.equals(java.util.Arrays.asList("b", "y", "x", "d"))
                        && deep.equals(java.util.Arrays.asList("y", "x")));

        deep.addAll(1, java.util.Arrays.asList("m", "n"));
        deep.subList(1, 3).clear();
        check("nested subList addAll and range removal propagate size changes",
                outer.equals(java.util.Arrays.asList("b", "y", "x", "d"))
                        && deep.equals(java.util.Arrays.asList("y", "x"))
                        && root.equals(java.util.Arrays.asList("a", "b", "y", "x", "d")));
    }

    private static void testNbtArrayMarkers() throws Exception {
        Class<?> parser = Class.forName("io.github.haswellcore.nbt.HaswellCore_JsonToNBT");
        Method parse = parser.getMethod("getTagFromJson", String.class);
        Object validIntArray = parse.invoke(null, "{numbers:[I;1,2]}");
        check("1.7 SNBT integer-array marker creates an int array with the expected values",
                hasPrimitiveArrayContents(getCompoundTagValue(validIntArray, "numbers"), int[].class, 1, 2));
        Object validByteArray = parse.invoke(null, "{numbers:[B;1b,2b]}");
        check("1.7 SNBT byte-array marker creates a byte array with the expected values",
                hasPrimitiveArrayContents(getCompoundTagValue(validByteArray, "numbers"), byte[].class, 1, 2));

        boolean rejectedLongArray = false;
        try {
            parse.invoke(null, "{numbers:[L;1,2]}");
        } catch (java.lang.reflect.InvocationTargetException expected) {
            Throwable cause = expected.getCause();
            rejectedLongArray = cause != null
                    && "io.github.haswellcore.nbt.HaswellCore_NBTException".equals(cause.getClass().getName());
        }
        check("unsupported long-array marker is rejected instead of misread as an int array",
                rejectedLongArray);
    }

    private static void testItemUtilHandlesEmptyStacks() {
        ItemStack dummy = org.bukkit.craftbukkit.v1_7_R4.inventory.CraftItemStack.asCraftMirror(null);
        check("ItemUtil returns null rather than dereferencing an empty CraftItemStack handle",
                ItemUtil.setItemStackNBTFromString(dummy, "{}") == null);
        check("ItemUtil returns null for a null item stack", ItemUtil.setItemStackNBTFromString(null, "{}") == null);
    }

    private static void testNumberConversionsCheckFinite() {
        boolean finiteAccepted = true;
        try {
            org.bukkit.util.NumberConversions.checkFinite(12.5D, "double not finite");
            org.bukkit.util.NumberConversions.checkFinite(-3.25F, "float not finite");
        } catch (IllegalArgumentException unexpected) {
            finiteAccepted = false;
        }
        check("NumberConversions.checkFinite accepts finite floats and doubles", finiteAccepted);
        check("NumberConversions.checkFinite rejects NaN and infinities for doubles",
                rejectsNonFiniteDoubles());
        check("NumberConversions.checkFinite rejects NaN and infinities for floats",
                rejectsNonFiniteFloats());
    }

    private static boolean rejectsNonFiniteDoubles() {
        for (double value : new double[] { Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY }) {
            try {
                org.bukkit.util.NumberConversions.checkFinite(value, "double not finite");
                return false;
            } catch (IllegalArgumentException expected) {
                if (!"double not finite".equals(expected.getMessage())) {
                    return false;
                }
            }
        }
        return true;
    }

    private static boolean rejectsNonFiniteFloats() {
        for (float value : new float[] { Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY }) {
            try {
                org.bukkit.util.NumberConversions.checkFinite(value, "float not finite");
                return false;
            } catch (IllegalArgumentException expected) {
                if (!"float not finite".equals(expected.getMessage())) {
                    return false;
                }
            }
        }
        return true;
    }

    private static void testClassLoaderOfUsesNamedPluginAsParent() {
        File fixtureRoot = null;
        try {
            JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
            if (compiler == null) {
                throw new IllegalStateException("A JDK is required to compile the class-loader fixture plugins");
            }

            fixtureRoot = Files.createTempDirectory("haswell-class-loader-of-").toFile();
            File pluginsDirectory = new File(fixtureRoot, "plugins");
            File providerSources = new File(fixtureRoot, "provider-src");
            File consumerSources = new File(fixtureRoot, "consumer-src");
            File providerClasses = new File(fixtureRoot, "provider-classes");
            File consumerClasses = new File(fixtureRoot, "consumer-classes");
            if (!pluginsDirectory.mkdirs()) {
                throw new IOException("Could not create plugin fixture directory " + pluginsDirectory);
            }

            File providerApiSource = writeFixtureSource(providerSources, "fixture/provider/SharedApi.java",
                    "package fixture.provider;\n"
                    + "public final class SharedApi {\n"
                    + "    public static int value() { return 42; }\n"
                    + "}\n");
            File providerMainSource = writeFixtureSource(providerSources, "fixture/provider/ProviderPlugin.java",
                    "package fixture.provider;\n"
                    + "public final class ProviderPlugin extends org.bukkit.plugin.java.JavaPlugin { }\n");
            String baseClasspath = System.getProperty("java.class.path");
            compileFixtureSources(compiler, providerClasses, baseClasspath, providerApiSource, providerMainSource);

            File consumerMainSource = writeFixtureSource(consumerSources, "fixture/consumer/ConsumerPlugin.java",
                    "package fixture.consumer;\n"
                    + "public final class ConsumerPlugin extends org.bukkit.plugin.java.JavaPlugin {\n"
                    + "    public ConsumerPlugin() {\n"
                    + "        if (fixture.provider.SharedApi.value() != 42) {\n"
                    + "            throw new IllegalStateException();\n"
                    + "        }\n"
                    + "    }\n"
                    + "}\n");
            compileFixtureSources(compiler, consumerClasses,
                    baseClasspath + File.pathSeparator + providerClasses.getAbsolutePath(), consumerMainSource);

            // Explicitly supply the consumer first. SimplePluginManager preserves this order while
            // resolving dependencies, so the test does not depend on filesystem or HashMap order.
            final File consumerJar = new File(pluginsDirectory, "SecondPlugin.jar");
            final File providerJar = new File(pluginsDirectory, "FirstPlugin.jar");
            createFixturePluginJar(consumerJar, consumerClasses,
                    "name: SecondPlugin\nversion: 1.0\nmain: fixture.consumer.ConsumerPlugin\n"
                    + "class-loader-of: FirstPlugin\n");
            createFixturePluginJar(providerJar, providerClasses,
                    "name: FirstPlugin\nversion: 1.0\nmain: fixture.provider.ProviderPlugin\n");
            File consumerFirstDirectory = new File(pluginsDirectory.getPath()) {
                private static final long serialVersionUID = 1L;

                @Override
                public File[] listFiles() {
                    return new File[] { consumerJar, providerJar };
                }
            };
            initializeClassLoaderFixtureConfig(fixtureRoot);

            final SimplePluginManager[] managerRef = new SimplePluginManager[1];
            final Logger logger = Logger.getLogger("HaswellClassLoaderOfSelfTest");
            Server testServer = (Server) Proxy.newProxyInstance(Server.class.getClassLoader(),
                    new Class<?>[] { Server.class }, new InvocationHandler() {
                        @Override
                        public Object invoke(Object proxy, Method method, Object[] args) {
                            if ("getLogger".equals(method.getName())) return logger;
                            if ("getUpdateFolder".equals(method.getName())) return "";
                            if ("getPluginManager".equals(method.getName())) return managerRef[0];
                            return defaultProxyValue(method.getReturnType());
                        }
                    });
            managerRef[0] = new SimplePluginManager(testServer, new SimpleCommandMap(testServer));
            managerRef[0].registerInterface(JavaPluginLoader.class);
            Plugin[] loaded = managerRef[0].loadPlugins(consumerFirstDirectory);

            Plugin provider = null;
            Plugin consumer = null;
            for (Plugin plugin : loaded) {
                if ("FirstPlugin".equals(plugin.getDescription().getName())) provider = plugin;
                if ("SecondPlugin".equals(plugin.getDescription().getName())) consumer = plugin;
            }
            boolean providerLoadedFirst = loaded.length == 2
                    && "FirstPlugin".equals(loaded[0].getDescription().getName())
                    && "SecondPlugin".equals(loaded[1].getDescription().getName());
            check("class-loader-of orders the named provider before a consumer encountered first",
                    providerLoadedFirst);

            ClassLoader providerLoader = provider == null ? null : provider.getClass().getClassLoader();
            ClassLoader consumerLoader = consumer == null ? null : consumer.getClass().getClassLoader();
            check("class-loader-of uses the named plugin loader as the consumer's parent",
                    providerLoader != null && consumerLoader != null
                            && consumerLoader.getParent() == providerLoader);

            boolean sharedApiResolvedFromProvider = false;
            if (consumerLoader != null && providerLoader != null) {
                try {
                    Class<?> sharedApi = Class.forName("fixture.provider.SharedApi", false, consumerLoader);
                    sharedApiResolvedFromProvider = sharedApi.getClassLoader() == providerLoader;
                } catch (ClassNotFoundException ignored) {
                }
            }
            check("consumer resolves the provider API through the specified class loader",
                    sharedApiResolvedFromProvider);
        } catch (Throwable failure) {
            check("class-loader-of plugin integration fixture executes", false);
            failure.printStackTrace(System.err);
        } finally {
            deleteRecursively(fixtureRoot);
        }
    }

    private static void initializeClassLoaderFixtureConfig(File fixtureRoot) {
        CauldronConfig testConfig = new CauldronConfig(
                new File(fixtureRoot, "cauldron-test.yml").getAbsolutePath(), "self-test") {
            @Override
            public void addCommands() {
                // The fixture only needs plugin-class-loader settings, not server commands.
            }

            @Override
            public void init() {
                // Avoid bootstrapping the full MinecraftServer while retaining real config getters.
            }
        };
        testConfig.set("plugin-settings.default.custom-class-loader", false);
        testConfig.set("plugin-settings.default.rfb-transformers", false);
        testConfig.set("plugin-settings.default.lw-transformers", false);
        testConfig.set("plugin-settings.default.plugin-transformers", false);
        MinecraftServer.cauldronConfig = testConfig;
    }

    private static File writeFixtureSource(File sourceRoot, String relativePath, String source) throws IOException {
        File file = new File(sourceRoot, relativePath);
        Files.createDirectories(file.toPath().getParent());
        Files.write(file.toPath(), source.getBytes(StandardCharsets.UTF_8));
        return file;
    }

    private static void compileFixtureSources(JavaCompiler compiler, File outputDirectory,
                                              String classpath, File... sourceFiles) throws IOException {
        if (!outputDirectory.mkdirs() && !outputDirectory.isDirectory()) {
            throw new IOException("Could not create fixture output directory " + outputDirectory);
        }
        List<String> arguments = new ArrayList<String>();
        arguments.add("-encoding");
        arguments.add("UTF-8");
        arguments.add("-classpath");
        arguments.add(classpath);
        arguments.add("-d");
        arguments.add(outputDirectory.getAbsolutePath());
        for (File sourceFile : sourceFiles) {
            arguments.add(sourceFile.getAbsolutePath());
        }
        ByteArrayOutputStream diagnostics = new ByteArrayOutputStream();
        int exitCode = compiler.run(null, diagnostics, diagnostics, arguments.toArray(new String[arguments.size()]));
        if (exitCode != 0) {
            throw new IOException("Fixture javac failed (exit=" + exitCode + "): " + diagnostics.toString("UTF-8"));
        }
    }

    private static void createFixturePluginJar(File jarFile, File classesDirectory, String pluginDescription)
            throws IOException {
        try (JarOutputStream jar = new JarOutputStream(Files.newOutputStream(jarFile.toPath()))) {
            jar.putNextEntry(new JarEntry("plugin.yml"));
            jar.write(pluginDescription.getBytes(StandardCharsets.UTF_8));
            jar.closeEntry();
            addFixtureClassesToJar(jar, classesDirectory, classesDirectory);
        }
    }

    private static void addFixtureClassesToJar(JarOutputStream jar, File root, File directory) throws IOException {
        File[] entries = directory.listFiles();
        if (entries == null) {
            throw new IOException("Could not list fixture classes in " + directory);
        }
        for (File entry : entries) {
            if (entry.isDirectory()) {
                addFixtureClassesToJar(jar, root, entry);
            } else {
                String name = root.toPath().relativize(entry.toPath()).toString().replace(File.separatorChar, '/');
                jar.putNextEntry(new JarEntry(name));
                Files.copy(entry.toPath(), jar);
                jar.closeEntry();
            }
        }
    }

    private static Object getCompoundTagValue(Object compound, String key) throws Exception {
        if (compound == null) {
            return null;
        }
        for (Class<?> type = compound.getClass(); type != null; type = type.getSuperclass()) {
            for (Field field : type.getDeclaredFields()) {
                if (Modifier.isStatic(field.getModifiers()) || !Map.class.isAssignableFrom(field.getType())) {
                    continue;
                }
                field.setAccessible(true);
                Object value = field.get(compound);
                if (value instanceof Map) {
                    Map<?, ?> tags = (Map<?, ?>) value;
                    if (tags.containsKey(key)) {
                        return tags.get(key);
                    }
                }
            }
        }
        return null;
    }

    private static boolean hasPrimitiveArrayContents(Object tag, Class<?> arrayType, int... expected) throws Exception {
        if (tag == null) {
            return false;
        }
        for (Class<?> type = tag.getClass(); type != null; type = type.getSuperclass()) {
            for (Field field : type.getDeclaredFields()) {
                if (Modifier.isStatic(field.getModifiers()) || field.getType() != arrayType) {
                    continue;
                }
                field.setAccessible(true);
                Object value = field.get(tag);
                if (value == null || Array.getLength(value) != expected.length) {
                    continue;
                }
                boolean matches = true;
                for (int i = 0; i < expected.length; i++) {
                    Object element = Array.get(value, i);
                    if (!(element instanceof Number) || ((Number) element).intValue() != expected[i]) {
                        matches = false;
                        break;
                    }
                }
                if (matches) {
                    return true;
                }
            }
        }
        return false;
    }

    private static void testLocaleNeutralCaseHandling() {
        Locale previousLocale = Locale.getDefault();
        java.util.Set<String> previousCommands = new java.util.HashSet<String>(
                org.spigotmc.VanillaCommandWrapper.allowedCommands);
        try {
            Locale.setDefault(new Locale("tr", "TR"));
            org.spigotmc.VanillaCommandWrapper.allowedCommands.clear();
            org.spigotmc.VanillaCommandWrapper.allowedCommands.add("info");
            org.bukkit.command.CommandSender sender = (org.bukkit.command.CommandSender)
                    Proxy.newProxyInstance(org.bukkit.command.CommandSender.class.getClassLoader(),
                            new Class<?>[]{org.bukkit.command.CommandSender.class}, new InvocationHandler() {
                                @Override
                                public Object invoke(Object proxy, Method method, Object[] args) {
                                    if ("hasPermission".equals(method.getName())) return Boolean.TRUE;
                                    if (method.getReturnType() == Boolean.TYPE) return Boolean.FALSE;
                                    if (method.getReturnType() == Integer.TYPE) return Integer.valueOf(0);
                                    return null;
                                }
                            });
            check("vanilla command completion is stable under Turkish locale",
                    org.spigotmc.VanillaCommandWrapper.complete(sender, "INF").contains("/info"));

            Method isWindowsOs = org.spigotmc.RestartCommand.class
                    .getDeclaredMethod("isWindowsOs", String.class);
            isWindowsOs.setAccessible(true);
            checkEquals("Windows OS detection is locale-neutral", Boolean.TRUE,
                    isWindowsOs.invoke(null, "Windows 11"));
            checkEquals("Darwin is not misclassified as Windows", Boolean.FALSE,
                    isWindowsOs.invoke(null, "Darwin"));
        } catch (Throwable failure) {
            check("locale-neutral case handling executes", false);
            failure.printStackTrace(System.err);
        } finally {
            Locale.setDefault(previousLocale);
            org.spigotmc.VanillaCommandWrapper.allowedCommands.clear();
            org.spigotmc.VanillaCommandWrapper.allowedCommands.addAll(previousCommands);
        }
    }

    private static void testWindowsRestartCommandPreservesPathArguments() {
        try {
            Method commandBuilder = org.spigotmc.RestartCommand.class
                    .getDeclaredMethod("windowsRestartCommand", File.class);
            commandBuilder.setAccessible(true);
            File script = new File("server directory & restart/restart script.bat");
            ProcessBuilder builder = (ProcessBuilder) commandBuilder.invoke(null, script);
            List<String> command = builder.command();

            boolean validCommand = command != null && command.size() == 5
                    && "cmd.exe".equals(command.get(0))
                    && "/d".equals(command.get(1))
                    && "/c".equals(command.get(2))
                    && "call".equals(command.get(3))
                    && script.getAbsolutePath().equals(command.get(4))
                    && builder.redirectInput() == ProcessBuilder.Redirect.INHERIT
                    && builder.redirectOutput() == ProcessBuilder.Redirect.INHERIT
                    && builder.redirectError() == ProcessBuilder.Redirect.INHERIT;
            check("Windows restart calls the script with its full path as one argument and inherits console IO",
                    validCommand);
        } catch (Throwable failure) {
            check("Windows restart command construction executes", false);
            failure.printStackTrace(System.err);
        }
    }

    private static void testArrayCommonSuperTypes() throws Exception {
        InputStream input = HaswellCoreCodeRegressionSelfTest.class
                .getResourceAsStream("/HaswellCoreCodeRegressionSelfTest.class");
        if (input == null) {
            throw new IllegalStateException("Could not load this self-test's class bytes for ASM");
        }
        ClassReader reader;
        try {
            reader = new ClassReader(input);
        } finally {
            input.close();
        }
        SafeAsmClassWriter writer = new SafeAsmClassWriter(reader, ClassWriter.COMPUTE_FRAMES);
        Method common = SafeAsmClassWriter.class.getDeclaredMethod(
                "getCommonSuperClass", String.class, String.class);
        common.setAccessible(true);

        checkCommon(common, writer, "[Ljava/lang/String;", "[Ljava/lang/Integer;", "[Ljava/lang/Object;",
                "String[] and Integer[] retain their Object[] common type");
        checkCommon(common, writer, "[[Ljava/lang/String;", "[[Ljava/lang/Integer;", "[[Ljava/lang/Object;",
                "two-dimensional reference arrays retain their common array type");
        checkCommon(common, writer, "[[Ljava/lang/String;", "[Ljava/lang/Object;", "[Ljava/lang/Object;",
                "different reference-array dimensions merge to Object[] when valid");
        checkCommon(common, writer, "[[I", "[[J", "[Ljava/lang/Object;",
                "arrays of incompatible primitive arrays merge to Object[]");
        checkCommon(common, writer, "[I", "[J", "java/lang/Object",
                "incompatible primitive arrays conservatively merge to Object");
        checkCommon(common, writer, "[I", "java/lang/Cloneable", "java/lang/Cloneable",
                "primitive arrays retain their Cloneable marker interface");
        checkCommon(common, writer, "[Ljava/lang/String;", "java/io/Serializable", "java/io/Serializable",
                "reference arrays retain their Serializable marker interface");
        checkCommon(common, writer, "[[I", "[Ljava/lang/Cloneable;", "[Ljava/lang/Cloneable;",
                "multi-dimensional primitive arrays retain reference-array marker component types");
    }

    private static void checkCommon(Method method, SafeAsmClassWriter writer,
                                    String left, String right, String expected, String message) throws Exception {
        Object actual = method.invoke(writer, left, right);
        checkEquals(message, expected, actual);
    }

    private static void testDamageCacheSeparatesWorlds() throws Exception {
        Method keyFactory = HaswellCoreProtection.class.getDeclaredMethod("damageCacheKey",
                UUID.class, UUID.class, Object.class, Integer.TYPE, Integer.TYPE, Integer.TYPE);
        keyFactory.setAccessible(true);
        UUID victim = UUID.fromString("00000000-0000-0000-0000-000000000001");
        UUID attacker = UUID.fromString("00000000-0000-0000-0000-000000000002");
        Object overworld = new Object();
        Object otherDimension = new Object();

        Object first = keyFactory.invoke(null, victim, attacker, overworld, 12, 64, -8);
        Object samePosition = keyFactory.invoke(null, victim, attacker, overworld, 12, 64, -8);
        Object otherWorld = keyFactory.invoke(null, victim, attacker, otherDimension, 12, 64, -8);
        check("damage cache key remains stable within one world", first.equals(samePosition));
        check("damage cache key distinguishes worlds at identical coordinates", !first.equals(otherWorld));
    }

    private static void testLoaderFixResolvesOverloadedMethods() throws Exception {
        Class<?> bridgeClass = Class.forName(
                "io.github.haswellcore.bootstrap.HaswellCoreLoaderFix$Bridge");
        Method sourceMethod = OverloadedRequest.class.getMethod("request", String.class);
        Method resolver = bridgeClass.getDeclaredMethod("resolveTargetMethod", Method.class, Class.class);
        resolver.setAccessible(true);
        Method selected = (Method) resolver.invoke(null, sourceMethod, OverloadedRequestTarget.class);
        check("LoaderFix selects the overload with matching parameter types",
                selected.getParameterTypes().length == 1
                        && selected.getParameterTypes()[0] == String.class);

        java.lang.reflect.Constructor<?> constructor = bridgeClass.getDeclaredConstructor(
                Object.class, ClassLoader.class, ClassLoader.class);
        constructor.setAccessible(true);
        ClassLoader loader = HaswellCoreCodeRegressionSelfTest.class.getClassLoader();
        InvocationHandler bridge = (InvocationHandler) constructor.newInstance(
                new OverloadedRequestTarget(), loader, loader);
        Object result = invokeBridge(bridge, sourceMethod, new Object[]{"session-id"});
        checkEquals("LoaderFix forwards to the matching overloaded request method",
                "string:session-id", result);

        Method genericSourceMethod = GenericRequest.class.getMethod("value");
        Method bridgeSelected = (Method) resolver.invoke(null, genericSourceMethod, CovariantRequestTarget.class);
        check("LoaderFix prefers the exact-return bridge for a covariant implementation",
                bridgeSelected.isBridge() && bridgeSelected.getReturnType() == Object.class);
        InvocationHandler covariantBridge = (InvocationHandler) constructor.newInstance(
                new CovariantRequestTarget(), loader, loader);
        checkEquals("LoaderFix invokes a covariant implementation through its compiler bridge",
                "covariant-result", invokeBridge(covariantBridge, genericSourceMethod, null));

        ClassLoader duplicateLoader = new ClassLoader(loader) {
            @Override
            protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
                if (!name.equals(CrossLoaderRequest.class.getName())
                        && !name.equals(LoaderFixPayload.class.getName())) {
                    return super.loadClass(name, resolve);
                }
                synchronized (getClassLoadingLock(name)) {
                    Class<?> loaded = findLoadedClass(name);
                    if (loaded == null) {
                        String resource = name.replace('.', '/') + ".class";
                        try (InputStream input = getParent().getResourceAsStream(resource)) {
                            if (input == null) {
                                throw new ClassNotFoundException(name);
                            }
                            java.io.ByteArrayOutputStream bytes = new java.io.ByteArrayOutputStream();
                            byte[] buffer = new byte[4096];
                            int count;
                            while ((count = input.read(buffer)) != -1) {
                                bytes.write(buffer, 0, count);
                            }
                            byte[] definition = bytes.toByteArray();
                            loaded = defineClass(name, definition, 0, definition.length);
                        } catch (java.io.IOException failure) {
                            throw new ClassNotFoundException(name, failure);
                        }
                    }
                    if (resolve) {
                        resolveClass(loaded);
                    }
                    return loaded;
                }
            }
        };
        Class<?> isolatedApi = duplicateLoader.loadClass(CrossLoaderRequest.class.getName());
        Class<?> isolatedPayload = duplicateLoader.loadClass(LoaderFixPayload.class.getName());
        Method isolatedMethod = isolatedApi.getMethod("request", isolatedPayload);
        Method isolatedMatch = (Method) resolver.invoke(null, isolatedMethod, CrossLoaderRequestTarget.class);
        check("LoaderFix matches duplicate parameter classes by binary name across classloaders",
                isolatedMatch.getParameterTypes()[0] == LoaderFixPayload.class);

        Object payload = isolatedPayload.getDeclaredConstructor().newInstance();
        isolatedPayload.getField("value").set(payload, "cross-loader");
        InvocationHandler crossLoaderBridge = (InvocationHandler) constructor.newInstance(
                new CrossLoaderRequestTarget(), loader, duplicateLoader);
        Object crossLoaderResult = invokeBridge(crossLoaderBridge, isolatedMethod, new Object[]{payload});
        checkEquals("LoaderFix converts and invokes the matching cross-loader overload",
                "payload:cross-loader", crossLoaderResult);

        Method convert = bridgeClass.getDeclaredMethod("conv", Object.class, ClassLoader.class, ClassLoader.class);
        convert.setAccessible(true);
        java.util.List<Object> payloadList = new java.util.ArrayList<Object>();
        payloadList.add(payload);
        Map<String, Object> payloadMap = new HashMap<String, Object>();
        payloadMap.put("items", payloadList);
        Map<?, ?> convertedMap = (Map<?, ?>) convert.invoke(null, payloadMap, duplicateLoader, loader);
        List<?> convertedList = (List<?>) convertedMap.get("items");
        Object convertedPayload = convertedList.get(0);
        check("LoaderFix recursively converts classloader-specific values inside JDK maps and lists",
                convertedMap != payloadMap && convertedList != payloadList
                        && convertedPayload.getClass() == LoaderFixPayload.class
                        && "cross-loader".equals(LoaderFixPayload.class.getField("value").get(convertedPayload)));
    }

    private static void testJavaMajorVersionParsing() throws Exception {
        Method parse = HaswellCoreMetadata.class.getDeclaredMethod("parseJavaMajorVersion", String.class);
        parse.setAccessible(true);
        checkEquals("Java 8 legacy version reports feature 8", Integer.valueOf(8),
                parse.invoke(null, "1.8.0_402"));
        checkEquals("Java early-access suffix keeps its numeric feature version", Integer.valueOf(25),
                parse.invoke(null, "25-ea+12"));
        checkEquals("Java 21 version with build metadata reports feature 21", Integer.valueOf(21),
                parse.invoke(null, "21.0.2+13"));

        Method timingsParse = org.spigotmc.CustomTimingsHandler.class
                .getDeclaredMethod("parseJavaMajorVersion", String.class);
        timingsParse.setAccessible(true);
        checkEquals("CustomTimingsHandler parses Java 8 without mistaking the minor component", Integer.valueOf(8),
                timingsParse.invoke(null, "1.8.0_402"));
        checkEquals("CustomTimingsHandler parses modern Java 17 as feature 17", Integer.valueOf(17),
                timingsParse.invoke(null, "17.0.10"));
        checkEquals("CustomTimingsHandler parses Java early-access versions", Integer.valueOf(25),
                timingsParse.invoke(null, "25-ea+12"));
        checkEquals("CustomTimingsHandler disables caller lookup for unrecognized versions", Integer.valueOf(-1),
                timingsParse.invoke(null, "unknown"));

        Field callerLookupAvailable = org.spigotmc.CustomTimingsHandler.class
                .getDeclaredField("sunReflectAvailable");
        Field callerLookupMethod = org.spigotmc.CustomTimingsHandler.class
                .getDeclaredField("getCallerClass");
        callerLookupAvailable.setAccessible(true);
        callerLookupMethod.setAccessible(true);
        Object previousLookupAvailability = callerLookupAvailable.get(null);
        Object previousLookupMethod = callerLookupMethod.get(null);
        String previousSpecificationVersion = System.getProperty("java.specification.version");
        String previousJavaVersion = System.getProperty("java.version");
        boolean modernVersionAccepted = false;
        try {
            // CI targets Java 8, so simulate the runtime properties that exposed the
            // original Java 17 failure while keeping this test executable on that JDK.
            System.setProperty("java.specification.version", "17");
            System.setProperty("java.version", "17.0.10");
            callerLookupAvailable.set(null, null);
            callerLookupMethod.set(null, null);

            org.spigotmc.CustomTimingsHandler parent =
                    new org.spigotmc.CustomTimingsHandler("modern-JVM-caller-lookup-parent");
            new org.spigotmc.CustomTimingsHandler("modern-JVM-caller-lookup-child", parent);
            modernVersionAccepted = Boolean.FALSE.equals(callerLookupAvailable.get(null))
                    && callerLookupMethod.get(null) == null;
        } catch (Throwable failure) {
            failure.printStackTrace(System.err);
        } finally {
            if (previousSpecificationVersion == null) {
                System.clearProperty("java.specification.version");
            } else {
                System.setProperty("java.specification.version", previousSpecificationVersion);
            }
            if (previousJavaVersion == null) {
                System.clearProperty("java.version");
            } else {
                System.setProperty("java.version", previousJavaVersion);
            }
            callerLookupAvailable.set(null, previousLookupAvailability);
            callerLookupMethod.set(null, previousLookupMethod);
        }
        check("CustomTimingsHandler constructors skip removed caller lookup on a simulated modern JDK",
                modernVersionAccepted);
    }

    private static void testBootstrapPropertiesPreserveJvmOverrides() throws Exception {
        Method apply = HaswellCoreServerMainHook.class.getDeclaredMethod("applyBootstrapProperties",
                java.util.Properties.class);
        apply.setAccessible(true);
        String canonical = "haswellcore.regression.injectOverride";
        String haswellAlias = "haswell.regression.injectOverride";
        String crucibleAlias = "crucible.regression.injectOverride";
        String previousCanonical = System.getProperty(canonical);
        String previousHaswellAlias = System.getProperty(haswellAlias);
        String previousCrucibleAlias = System.getProperty(crucibleAlias);
        boolean sameKeyWins = false;
        boolean haswellJvmAliasWins = false;
        boolean crucibleJvmAliasWins = false;
        boolean fileAliasesStillMirror = false;
        try {
            java.util.Properties injected = new java.util.Properties();
            System.setProperty(canonical, "from-jvm");
            injected.setProperty(canonical, "from-file");
            apply.invoke(null, injected);
            sameKeyWins = "from-jvm".equals(System.getProperty(canonical));

            System.clearProperty(canonical);
            System.clearProperty(crucibleAlias);
            System.setProperty(haswellAlias, "haswell-jvm");
            injected.clear();
            injected.setProperty(canonical, "modern-file");
            apply.invoke(null, injected);
            haswellJvmAliasWins = "haswell-jvm".equals(System.getProperty(canonical));

            System.clearProperty(canonical);
            System.clearProperty(haswellAlias);
            System.setProperty(crucibleAlias, "crucible-jvm");
            injected.clear();
            injected.setProperty(canonical, "modern-file");
            apply.invoke(null, injected);
            crucibleJvmAliasWins = "crucible-jvm".equals(System.getProperty(canonical));

            System.clearProperty(canonical);
            System.clearProperty(haswellAlias);
            System.clearProperty(crucibleAlias);
            injected.clear();
            injected.setProperty(haswellAlias, "haswell-file");
            apply.invoke(null, injected);
            boolean haswellFileAliasMirrors = "haswell-file".equals(System.getProperty(canonical));

            System.clearProperty(canonical);
            System.clearProperty(haswellAlias);
            System.clearProperty(crucibleAlias);
            injected.clear();
            injected.setProperty(crucibleAlias, "crucible-file");
            apply.invoke(null, injected);
            boolean crucibleFileAliasMirrors = "crucible-file".equals(System.getProperty(canonical));
            fileAliasesStillMirror = haswellFileAliasMirrors && crucibleFileAliasMirrors;
        } finally {
            restoreSystemProperty(canonical, previousCanonical);
            restoreSystemProperty(haswellAlias, previousHaswellAlias);
            restoreSystemProperty(crucibleAlias, previousCrucibleAlias);
        }
        check("canonical and both generations of JVM aliases take precedence over inject.properties",
                sameKeyWins && haswellJvmAliasWins && crucibleJvmAliasWins);
        check("legacy properties from inject.properties still mirror to the canonical name",
                fileAliasesStillMirror);
    }

    private static void testInjectPropertiesResolveBesideServerJar() throws Exception {
        Method resolve = HaswellCoreServerMainHook.class.getDeclaredMethod("resolveInjectPropertiesFile",
                Path.class, Path.class);
        resolve.setAccessible(true);
        Path temporaryRoot = Files.createTempDirectory("haswell-inject-properties-");
        try {
            Path serverDirectory = Files.createDirectories(temporaryRoot.resolve("server"));
            Path libraryRoot = Files.createDirectories(serverDirectory.resolve("libraries"));
            Path workingDirectory = Files.createDirectories(temporaryRoot.resolve("wrapper-cwd"));
            File besideJar = serverDirectory.resolve("inject.properties").toFile();
            File legacyWorkingDirectory = workingDirectory.resolve("inject.properties").toFile();

            File initial = (File) resolve.invoke(null, libraryRoot, workingDirectory);
            check("new bootstrap config defaults to the directory beside the server jar",
                    besideJar.equals(initial));

            Files.write(legacyWorkingDirectory.toPath(), new byte[] { 1 });
            File legacy = (File) resolve.invoke(null, libraryRoot, workingDirectory);
            check("existing working-directory bootstrap config remains a compatibility fallback",
                    legacyWorkingDirectory.equals(legacy));

            Files.write(besideJar.toPath(), new byte[] { 2 });
            File preferred = (File) resolve.invoke(null, libraryRoot, workingDirectory);
            check("jar-adjacent bootstrap config takes precedence when both locations exist",
                    besideJar.equals(preferred));

            Method write = HaswellCoreServerMainHook.class.getDeclaredMethod(
                    "writeInjectPropertiesAtomically", File.class, byte[].class);
            write.setAccessible(true);
            Path fallback = temporaryRoot.resolve("fallback-inject.properties");
            write.invoke(null, fallback.toFile(), "complete=true\n".getBytes(StandardCharsets.UTF_8));
            check("fallback bootstrap properties are installed as a complete staged file",
                    "complete=true\n".equals(new String(Files.readAllBytes(fallback), StandardCharsets.UTF_8)));

            Files.write(fallback, "keep existing properties\n".getBytes(StandardCharsets.UTF_8));
            boolean failedAsExpected = false;
            try {
                write.invoke(null, fallback.toFile(), (Object) null);
            } catch (InvocationTargetException expected) {
                failedAsExpected = expected.getCause() instanceof NullPointerException;
            }
            check("failed bootstrap-properties staging preserves the previous file",
                    failedAsExpected && "keep existing properties\n".equals(
                            new String(Files.readAllBytes(fallback), StandardCharsets.UTF_8)));

            Path linkedProperties = temporaryRoot.resolve("linked-inject.properties");
            Path linkedTarget = temporaryRoot.resolve("linked-inject-target.properties");
            Files.createSymbolicLink(linkedProperties, linkedTarget.getFileName());
            write.invoke(null, linkedProperties.toFile(), "through-link=true\n".getBytes(StandardCharsets.UTF_8));
            check("fallback bootstrap-properties creation preserves a configured symlink",
                    Files.isSymbolicLink(linkedProperties)
                            && "through-link=true\n".equals(
                                    new String(Files.readAllBytes(linkedTarget), StandardCharsets.UTF_8)));
        } finally {
            deleteRecursively(temporaryRoot.toFile());
        }
    }

    private static void restoreSystemProperty(String name, String value) {
        if (value == null) {
            System.clearProperty(name);
        } else {
            System.setProperty(name, value);
        }
    }

    private static void testLocalizationDirectoryResolution() throws Exception {
        Method resolve = HaswellCoreLang.class.getDeclaredMethod("resolveExternalDirectory",
                Path.class, Path.class, String.class);
        resolve.setAccessible(true);
        Method resolveDefault = HaswellCoreLang.class.getDeclaredMethod("resolveDefaultExternalDirectory",
                Path.class, Path.class);
        resolveDefault.setAccessible(true);
        Path temporaryRoot = Files.createTempDirectory("haswell-lang-directory-");
        try {
            Path serverDirectory = Files.createDirectories(temporaryRoot.resolve("server"));
            Path libraryRoot = Files.createDirectories(serverDirectory.resolve("libraries"));
            Path workingDirectory = Files.createDirectories(temporaryRoot.resolve("wrapper-cwd"));
            Path besideJar = serverDirectory.resolve("custom-lang");
            Path legacyWorkingDirectory = workingDirectory.resolve("custom-lang");

            File initial = (File) resolve.invoke(null, libraryRoot, workingDirectory, "custom-lang");
            check("relative custom localization paths default beside the server jar", besideJar.toFile().equals(initial));

            Files.createDirectories(legacyWorkingDirectory);
            File fallback = (File) resolve.invoke(null, libraryRoot, workingDirectory, "custom-lang");
            check("existing relative localization directories in CWD remain a compatibility fallback",
                    legacyWorkingDirectory.toFile().equals(fallback));

            Files.createDirectories(besideJar);
            File preferred = (File) resolve.invoke(null, libraryRoot, workingDirectory, "custom-lang");
            check("jar-adjacent localization directory wins over a CWD fallback", besideJar.toFile().equals(preferred));

            Path absoluteDirectory = Files.createDirectories(temporaryRoot.resolve("absolute-lang"));
            File absolute = (File) resolve.invoke(null, libraryRoot, workingDirectory, absoluteDirectory.toString());
            check("absolute localization paths are preserved", absoluteDirectory.toFile().equals(absolute));

            Path defaultServerDirectory = Files.createDirectories(temporaryRoot.resolve("default-server"));
            Path defaultLibraryRoot = Files.createDirectories(defaultServerDirectory.resolve("libraries"));
            Path defaultWorkingDirectory = Files.createDirectories(temporaryRoot.resolve("default-cwd"));
            File defaultPath = (File) resolveDefault.invoke(null, defaultLibraryRoot, defaultWorkingDirectory);
            check("the default localization folder is beside the server jar",
                    defaultServerDirectory.resolve("haswellcore-lang").toFile().equals(defaultPath));

            Path legacyDefault = Files.createDirectories(defaultWorkingDirectory.resolve("haswell-core-lang"));
            File legacy = (File) resolveDefault.invoke(null, defaultLibraryRoot, defaultWorkingDirectory);
            check("the pre-rename localization directory remains a fallback", legacyDefault.toFile().equals(legacy));

            Path currentDefault = Files.createDirectories(defaultWorkingDirectory.resolve("haswellcore-lang"));
            File currentWins = (File) resolveDefault.invoke(null, defaultLibraryRoot, defaultWorkingDirectory);
            check("the current localization directory wins over the legacy directory",
                    currentDefault.toFile().equals(currentWins));

            Path currentBesideJar = Files.createDirectories(defaultServerDirectory.resolve("haswellcore-lang"));
            File jarCurrentWins = (File) resolveDefault.invoke(null, defaultLibraryRoot, defaultWorkingDirectory);
            check("the current jar-adjacent localization directory wins over all fallbacks",
                    currentBesideJar.toFile().equals(jarCurrentWins));
        } finally {
            deleteRecursively(temporaryRoot.toFile());
        }
    }

    private static void testChunkDumpUsesFloorBasedChunkCoordinates() throws Exception {
        Method chunkCoordinate = CauldronHooks.class.getDeclaredMethod("entityChunkCoordinate", double.class);
        chunkCoordinate.setAccessible(true);
        checkEquals("entity just west of the origin belongs to chunk -1", Integer.valueOf(-1),
                chunkCoordinate.invoke(null, -0.1D));
        checkEquals("entity just west of negative chunk boundary belongs to chunk -2", Integer.valueOf(-2),
                chunkCoordinate.invoke(null, -16.0001D));
        checkEquals("entity on negative chunk boundary stays in chunk -1", Integer.valueOf(-1),
                chunkCoordinate.invoke(null, -16.0D));
        checkEquals("entity just east of positive chunk boundary stays in chunk 0", Integer.valueOf(0),
                chunkCoordinate.invoke(null, 15.9999D));
        checkEquals("entity on positive chunk boundary belongs to chunk 1", Integer.valueOf(1),
                chunkCoordinate.invoke(null, 16.0D));
    }

    private static void testDumpFileNamesDoNotCollideWithinOneSecond() throws Exception {
        Path temporaryDirectory = Files.createTempDirectory("haswell-dump-name-");
        try {
            File first = CauldronHooks.uniqueDumpFile(temporaryDirectory.toFile(), "chunk-info-", ".txt");
            File second = CauldronHooks.uniqueDumpFile(temporaryDirectory.toFile(), "chunk-info-", ".txt");
            check("consecutive dump requests receive distinct timestamped paths",
                    !first.equals(second) && !first.exists() && !second.exists());

            Files.createFile(first.toPath());
            File afterExisting = CauldronHooks.uniqueDumpFile(
                    temporaryDirectory.toFile(), "chunk-info-", ".txt");
            check("dump path generation avoids a filename left by an earlier request",
                    !first.equals(afterExisting) && !second.equals(afterExisting) && !afterExisting.exists());
        } finally {
            deleteRecursively(temporaryDirectory.toFile());
        }
    }

    private static void testCollisionWarningCacheIsBounded() throws Exception {
        Field maxEntriesField = CauldronHooks.class.getDeclaredField("MAX_RECENT_COLLISION_WARNINGS");
        maxEntriesField.setAccessible(true);
        int maxEntries = maxEntriesField.getInt(null);
        Method trim = CauldronHooks.class.getDeclaredMethod("trimRecentWarnings", java.util.LinkedHashMap.class);
        trim.setAccessible(true);
        java.util.LinkedHashMap<Integer, Long> cache =
                new java.util.LinkedHashMap<Integer, Long>(16, 0.75f, true);
        for (int i = 0; i < maxEntries; i++) {
            cache.put(Integer.valueOf(i), Long.valueOf(i));
        }
        cache.get(Integer.valueOf(0)); // Keep the most recently used entry when the limit is enforced.
        cache.put(Integer.valueOf(maxEntries), Long.valueOf(maxEntries));
        trim.invoke(null, cache);
        check("collision warning suppression keeps its LRU cache within the configured bound",
                cache.size() == maxEntries && cache.containsKey(Integer.valueOf(0))
                        && !cache.containsKey(Integer.valueOf(1)) && cache.containsKey(Integer.valueOf(maxEntries)));
    }

    private static void testConfigSaveStagesBeforeReplacing() throws Exception {
        Class<?> mapperClass = Class.forName("io.github.haswellcore.util.config.BaseConfigMapper");
        Method write = mapperClass.getDeclaredMethod("writeAtomically", File.class, String.class);
        write.setAccessible(true);
        Path temporaryDirectory = Files.createTempDirectory("haswell-config-atomic-");
        File config = temporaryDirectory.resolve("HaswellCore.yml").toFile();
        try {
            Files.write(config.toPath(), "original config\n".getBytes(StandardCharsets.UTF_8));
            write.invoke(null, config, "replacement config\n");
            String replaced = new String(Files.readAllBytes(config.toPath()), StandardCharsets.UTF_8);
            checkEquals("atomic config writer installs the complete replacement", "replacement config\n", replaced);

            Files.write(config.toPath(), "preserve on failure\n".getBytes(StandardCharsets.UTF_8));
            boolean failedAsExpected = false;
            try {
                write.invoke(null, config, (Object) null);
            } catch (InvocationTargetException expected) {
                failedAsExpected = expected.getCause() instanceof NullPointerException;
            }
            String preserved = new String(Files.readAllBytes(config.toPath()), StandardCharsets.UTF_8);
            check("failed staged config writes preserve the last good file",
                    failedAsExpected && "preserve on failure\n".equals(preserved));
        } finally {
            deleteRecursively(temporaryDirectory.toFile());
        }
    }

    private static void testForgeConfigReplacementPreservesOldFileOnFailure() throws Exception {
        Class<?> configurationClass = Class.forName("net.minecraftforge.common.config.Configuration");
        Method replace = configurationClass.getDeclaredMethod("replaceConfigFile", Path.class, Path.class);
        replace.setAccessible(true);
        Path directory = Files.createTempDirectory("haswell-forge-config-");
        Path target = directory.resolve("mod.cfg");
        try {
            Files.write(target, "old configuration\n".getBytes(StandardCharsets.UTF_8));
            Path staged = Files.createTempFile(directory, "staged-", ".tmp");
            Files.write(staged, "new configuration\n".getBytes(StandardCharsets.UTF_8));
            replace.invoke(null, staged, target);
            checkEquals("Forge config replacement installs the staged content",
                    "new configuration\n",
                    new String(Files.readAllBytes(target), StandardCharsets.UTF_8));
            check("Forge config replacement consumes the staged file", !Files.exists(staged));

            Files.write(target, "keep this configuration\n".getBytes(StandardCharsets.UTF_8));
            boolean failedAsExpected = false;
            try {
                replace.invoke(null, directory.resolve("missing.tmp"), target);
            } catch (InvocationTargetException expected) {
                failedAsExpected = expected.getCause() instanceof IOException;
            }
            check("failed Forge config replacement leaves the previous file intact",
                    failedAsExpected && "keep this configuration\n".equals(
                            new String(Files.readAllBytes(target), StandardCharsets.UTF_8)));

            Path realConfig = directory.resolve("real-config.cfg");
            Path configLink = directory.resolve("linked-config.cfg");
            Files.write(realConfig, "old linked config\n".getBytes(StandardCharsets.UTF_8));
            Files.createSymbolicLink(configLink, realConfig.getFileName());
            Method resolveTarget = configurationClass.getDeclaredMethod("resolveConfigTarget", Path.class);
            resolveTarget.setAccessible(true);
            Path resolvedTarget = (Path) resolveTarget.invoke(null, configLink);
            Path linkedStaged = Files.createTempFile(directory, "linked-staged-", ".tmp");
            Files.write(linkedStaged, "new linked config\n".getBytes(StandardCharsets.UTF_8));
            replace.invoke(null, linkedStaged, resolvedTarget);
            check("Forge config replacement updates the target without replacing its symlink",
                    Files.isSymbolicLink(configLink)
                            && "new linked config\n".equals(
                                    new String(Files.readAllBytes(realConfig), StandardCharsets.UTF_8)));

            Method moveCorruptConfig = configurationClass.getDeclaredMethod(
                    "moveCorruptConfigToBackup", Path.class, Path.class);
            moveCorruptConfig.setAccessible(true);
            Path corruptConfig = directory.resolve("corrupt.cfg");
            Path errorBackup = directory.resolve("corrupt.cfg.errored");
            Files.write(corruptConfig, "corrupt config\n".getBytes(StandardCharsets.UTF_8));
            moveCorruptConfig.invoke(null, corruptConfig, errorBackup);
            check("corrupt Forge config is moved to a recovery copy",
                    !Files.exists(corruptConfig) && "corrupt config\n".equals(
                            new String(Files.readAllBytes(errorBackup), StandardCharsets.UTF_8)));

            Path secondCorruptConfig = directory.resolve("second-corrupt.cfg");
            Files.write(secondCorruptConfig, "second corrupt config\n".getBytes(StandardCharsets.UTF_8));
            boolean existingBackupRejected = false;
            try {
                moveCorruptConfig.invoke(null, secondCorruptConfig, errorBackup);
            } catch (InvocationTargetException expected) {
                existingBackupRejected = expected.getCause() instanceof java.nio.file.FileAlreadyExistsException;
            }
            check("corrupt-config backup never overwrites an earlier recovery copy",
                    existingBackupRejected && Files.exists(secondCorruptConfig)
                            && "corrupt config\n".equals(
                                    new String(Files.readAllBytes(errorBackup), StandardCharsets.UTF_8)));

            Class<?> chunkManagerClass = Class.forName("net.minecraftforge.common.ForgeChunkManager");
            Method moveBackup = chunkManagerClass.getDeclaredMethod("moveInvalidConfigToBackup", Path.class, Path.class);
            moveBackup.setAccessible(true);
            Path invalidConfig = directory.resolve("forgeChunkLoading.cfg");
            Path backup = directory.resolve("forgeChunkLoading.cfg.bak");
            Files.write(invalidConfig, "new invalid config\n".getBytes(StandardCharsets.UTF_8));
            Files.write(backup, "previous backup\n".getBytes(StandardCharsets.UTF_8));
            moveBackup.invoke(null, invalidConfig, backup);
            check("invalid Forge chunk config atomically replaces the backup without a delete gap",
                    !Files.exists(invalidConfig) && "new invalid config\n".equals(
                            new String(Files.readAllBytes(backup), StandardCharsets.UTF_8)));

            Files.write(backup, "preserve previous backup\n".getBytes(StandardCharsets.UTF_8));
            boolean backupFailedAsExpected = false;
            try {
                moveBackup.invoke(null, directory.resolve("missing-invalid.cfg"), backup);
            } catch (InvocationTargetException expected) {
                backupFailedAsExpected = expected.getCause() instanceof IOException;
            }
            check("failed invalid-config backup leaves the previous backup intact",
                    backupFailedAsExpected && "preserve previous backup\n".equals(
                            new String(Files.readAllBytes(backup), StandardCharsets.UTF_8)));
        } finally {
            deleteRecursively(directory.toFile());
        }
    }

    private static void testUsernameCacheSaveStagesBeforeReplacing() throws Exception {
        Class<?> usernameCacheClass = Class.forName("net.minecraftforge.common.UsernameCache");
        Method write = usernameCacheClass.getDeclaredMethod("writeAtomically", String.class, File.class);
        write.setAccessible(true);
        Path directory = Files.createTempDirectory("haswell-username-cache-");
        Path target = directory.resolve("usernamecache.json");
        try {
            Files.write(target, "{\"old\":\"entry\"}\n".getBytes(StandardCharsets.UTF_8));
            write.invoke(null, "{\"new\":\"entry\"}\n", target.toFile());
            check("username cache installs a complete staged JSON snapshot",
                    "{\"new\":\"entry\"}\n".equals(
                            new String(Files.readAllBytes(target), StandardCharsets.UTF_8)));

            Files.write(target, "{\"keep\":\"last good\"}\n".getBytes(StandardCharsets.UTF_8));
            boolean failedAsExpected = false;
            try {
                write.invoke(null, (Object) null, target.toFile());
            } catch (InvocationTargetException expected) {
                failedAsExpected = expected.getCause() instanceof NullPointerException;
            }
            check("failed username-cache staging preserves the previous JSON file",
                    failedAsExpected && "{\"keep\":\"last good\"}\n".equals(
                            new String(Files.readAllBytes(target), StandardCharsets.UTF_8)));

            Path realCache = directory.resolve("real-usernamecache.json");
            Path cacheLink = directory.resolve("linked-usernamecache.json");
            Files.write(realCache, "{\"old\":\"linked\"}\n".getBytes(StandardCharsets.UTF_8));
            Files.createSymbolicLink(cacheLink, realCache.getFileName());
            write.invoke(null, "{\"new\":\"linked\"}\n", cacheLink.toFile());
            check("username-cache update preserves a configured symlink",
                    Files.isSymbolicLink(cacheLink)
                            && "{\"new\":\"linked\"}\n".equals(
                                    new String(Files.readAllBytes(realCache), StandardCharsets.UTF_8)));
        } finally {
            deleteRecursively(directory.toFile());
        }
    }

    private static void testFileUtilCopyCompletesAndPreservesContents() throws Exception {
        Path directory = Files.createTempDirectory("haswell-file-copy-");
        File source = directory.resolve("update.jar").toFile();
        File target = directory.resolve("plugin.jar").toFile();
        byte[] expected = new byte[256 * 1024 + 17];
        for (int i = 0; i < expected.length; i++) {
            expected[i] = (byte) (i * 31 + 7);
        }
        try {
            Files.write(source.toPath(), expected);
            Files.write(target.toPath(), "old plugin".getBytes(StandardCharsets.UTF_8));
            boolean copied = org.bukkit.util.FileUtil.copy(source, target);
            check("plugin update copy returns success and preserves every byte",
                    copied && java.util.Arrays.equals(expected, Files.readAllBytes(target.toPath())));
            byte[] beforeSelfCopy = Files.readAllBytes(target.toPath());
            check("copying a file onto itself does not truncate it",
                    org.bukkit.util.FileUtil.copy(target, target)
                            && java.util.Arrays.equals(beforeSelfCopy, Files.readAllBytes(target.toPath())));

            Files.write(target.toPath(), "preserve plugin jar".getBytes(StandardCharsets.UTF_8));
            Method replace = org.bukkit.util.FileUtil.class.getDeclaredMethod(
                    "replaceFileAtomically", Path.class, Path.class);
            replace.setAccessible(true);
            boolean failedAsExpected = false;
            try {
                replace.invoke(null, directory.resolve("missing.tmp"), target.toPath());
            } catch (InvocationTargetException expectedFailure) {
                failedAsExpected = expectedFailure.getCause() instanceof IOException;
            }
            check("failed plugin update replacement preserves the installed jar",
                    failedAsExpected && "preserve plugin jar".equals(
                            new String(Files.readAllBytes(target.toPath()), StandardCharsets.UTF_8)));
        } finally {
            deleteRecursively(directory.toFile());
        }
    }

    private static void testBukkitYamlSaveStagesBeforeReplacing() throws Exception {
        Path directory = Files.createTempDirectory("haswell-bukkit-yaml-");
        Path target = directory.resolve("config.yml");
        try {
            Files.write(target, "old config\n".getBytes(StandardCharsets.UTF_8));
            org.bukkit.configuration.file.YamlConfiguration yaml =
                    new org.bukkit.configuration.file.YamlConfiguration();
            yaml.set("audit.regression", "saved");
            yaml.save(target.toFile());
            String saved = new String(Files.readAllBytes(target), StandardCharsets.UTF_8);
            check("Bukkit YAML save writes valid serialized data over an existing file",
                    saved.contains("audit:") && saved.contains("regression: saved")
                            && !saved.contains("old config"));

            Path linkedTarget = directory.resolve("real-config.yml");
            Path configLink = directory.resolve("linked-config.yml");
            Files.write(linkedTarget, "old linked config\n".getBytes(StandardCharsets.UTF_8));
            Files.createSymbolicLink(configLink, linkedTarget.getFileName());
            yaml.save(configLink.toFile());
            String linkedSaved = new String(Files.readAllBytes(linkedTarget), StandardCharsets.UTF_8);
            check("Bukkit YAML save updates the target without replacing a configured symlink",
                    Files.isSymbolicLink(configLink) && linkedSaved.contains("regression: saved")
                            && !linkedSaved.contains("old linked config"));

            Class<?> fileConfigurationClass = Class.forName("org.bukkit.configuration.file.FileConfiguration");
            Method replace = fileConfigurationClass.getDeclaredMethod("replaceFileAtomically", Path.class, Path.class);
            replace.setAccessible(true);
            Files.write(target, "last good config\n".getBytes(StandardCharsets.UTF_8));
            boolean failedAsExpected = false;
            try {
                replace.invoke(null, directory.resolve("missing.tmp"), target);
            } catch (InvocationTargetException expected) {
                failedAsExpected = expected.getCause() instanceof IOException;
            }
            check("failed Bukkit config replacement leaves the last good file intact",
                    failedAsExpected && "last good config\n".equals(
                            new String(Files.readAllBytes(target), StandardCharsets.UTF_8)));
        } finally {
            deleteRecursively(directory.toFile());
        }
    }

    private static void testBukkitPluginResourceSaveIsAtomic() throws Exception {
        Class<?> javaPluginClass = Class.forName("org.bukkit.plugin.java.JavaPlugin");
        Method copy = javaPluginClass.getDeclaredMethod(
                "copyResourceAtomically", InputStream.class, File.class, boolean.class);
        copy.setAccessible(true);
        Path directory = Files.createTempDirectory("haswell-plugin-resource-");
        Path target = directory.resolve("config.yml");
        try {
            Files.write(target, "old plugin config".getBytes(StandardCharsets.UTF_8));
            TrackingInputStream replacement = new TrackingInputStream("new plugin config".getBytes(StandardCharsets.UTF_8));
            boolean copied = Boolean.TRUE.equals(copy.invoke(null, replacement, target.toFile(), true));
            check("Bukkit plugin resource replacement writes the full file and closes the resource",
                    copied && replacement.closed && "new plugin config".equals(
                            new String(Files.readAllBytes(target), StandardCharsets.UTF_8)));

            Files.write(target, "keep existing resource".getBytes(StandardCharsets.UTF_8));
            TrackingInputStream ignored = new TrackingInputStream("must not replace".getBytes(StandardCharsets.UTF_8));
            boolean skipped = Boolean.FALSE.equals(copy.invoke(null, ignored, target.toFile(), false));
            check("Bukkit saveResource(false) preserves existing files and closes the resource",
                    skipped && ignored.closed && "keep existing resource".equals(
                            new String(Files.readAllBytes(target), StandardCharsets.UTF_8)));

            FailingInputStream failing = new FailingInputStream();
            boolean failedAsExpected = false;
            try {
                copy.invoke(null, failing, target.toFile(), true);
            } catch (InvocationTargetException expected) {
                failedAsExpected = expected.getCause() instanceof IOException;
            }
            check("failed Bukkit resource copy leaves the previous file intact and closes the input",
                    failedAsExpected && failing.closed && "keep existing resource".equals(
                            new String(Files.readAllBytes(target), StandardCharsets.UTF_8)));

            Path realTarget = directory.resolve("real-resource.yml");
            Path link = directory.resolve("linked-resource.yml");
            Files.write(realTarget, "old linked resource".getBytes(StandardCharsets.UTF_8));
            Files.createSymbolicLink(link, realTarget.getFileName());
            TrackingInputStream linked = new TrackingInputStream("new linked resource".getBytes(StandardCharsets.UTF_8));
            boolean linkedCopy = Boolean.TRUE.equals(copy.invoke(null, linked, link.toFile(), true));
            check("Bukkit plugin resource replacement updates a symlink target without unlinking it",
                    linkedCopy && linked.closed && Files.isSymbolicLink(link)
                            && "new linked resource".equals(
                                    new String(Files.readAllBytes(realTarget), StandardCharsets.UTF_8)));
        } finally {
            deleteRecursively(directory.toFile());
        }
    }

    private static void testLibraryChecksumWriteIsAtomic() throws Exception {
        Method write = LibraryManager.class.getDeclaredMethod("writeChecksumAtomically", Path.class, String.class);
        write.setAccessible(true);
        Path directory = Files.createTempDirectory("haswell-checksum-write-");
        Path checksum = directory.resolve("library.jar.md5");
        try {
            Files.write(checksum, "old checksum\n".getBytes(StandardCharsets.UTF_8));
            write.invoke(null, checksum, "new checksum\n");
            check("library integrity records replace the checksum as a complete staged file",
                    "new checksum\n".equals(new String(Files.readAllBytes(checksum), StandardCharsets.UTF_8)));

            Files.write(checksum, "last good checksum\n".getBytes(StandardCharsets.UTF_8));
            boolean failedAsExpected = false;
            try {
                write.invoke(null, checksum, (Object) null);
            } catch (InvocationTargetException expected) {
                failedAsExpected = expected.getCause() instanceof NullPointerException;
            }
            check("failed checksum staging preserves the previous integrity record",
                    failedAsExpected && "last good checksum\n".equals(
                            new String(Files.readAllBytes(checksum), StandardCharsets.UTF_8)));

            Path realChecksum = directory.resolve("real-library.md5");
            Path checksumLink = directory.resolve("linked-library.md5");
            Files.write(realChecksum, "old linked checksum\n".getBytes(StandardCharsets.UTF_8));
            Files.createSymbolicLink(checksumLink, realChecksum.getFileName());
            write.invoke(null, checksumLink, "new linked checksum\n");
            check("checksum update preserves the target of a configured symlink",
                    Files.isSymbolicLink(checksumLink)
                            && "new linked checksum\n".equals(
                                    new String(Files.readAllBytes(realChecksum), StandardCharsets.UTF_8)));
        } finally {
            deleteRecursively(directory.toFile());
        }
    }

    private static void testCoFHProbeUsesForgeRuntimeMode() throws Exception {
        String key = "fml.deobfuscatedEnvironment";
        Map<String, Object> previousBlackboard = Launch.blackboard;
        Map<String, Object> blackboard = previousBlackboard;
        if (blackboard == null) {
            blackboard = new HashMap<String, Object>();
            Launch.blackboard = blackboard;
        }

        try {
            boolean hadPrevious = blackboard.containsKey(key);
            Object previous = blackboard.get(key);
            ClassLoader contextLoader = Thread.currentThread().getContextClassLoader();
            boolean launchLoaderAvailable = contextLoader instanceof LaunchClassLoader;
            check("CoFH runtime-mode regression uses the LaunchClassLoader test fixture", launchLoaderAvailable);
            if (!launchLoaderAvailable) {
                return;
            }

            LaunchClassLoader launchLoader = (LaunchClassLoader) contextLoader;
            String className = HaswellCoreCodeRegressionSelfTest.class.getName();
            byte[] original = launchLoader.getClassBytes(className);
            try {
                blackboard.put(key, Boolean.FALSE);
                byte[] runtimeObfResult = HaswellCoreRuntimeCompat
                        .getClassBytesForCoFHProbe(launchLoader, className);
                check("CoFH probe follows Forge's runtime-deobfuscation decision even if MCP bytes are visible",
                        original != null && runtimeObfResult == null);

                blackboard.put(key, Boolean.TRUE);
                byte[] deobfResult = HaswellCoreRuntimeCompat
                        .getClassBytesForCoFHProbe(launchLoader, className);
                check("CoFH probe preserves the original class lookup in a deobfuscated workspace",
                        java.util.Arrays.equals(original, deobfResult));

                blackboard.remove(key);
                byte[] fallbackResult = HaswellCoreRuntimeCompat
                        .getClassBytesForCoFHProbe(launchLoader, className);
                check("CoFH probe preserves its old behavior when Forge has not published a mode",
                        java.util.Arrays.equals(original, fallbackResult));
            } finally {
                if (hadPrevious) {
                    blackboard.put(key, previous);
                } else {
                    blackboard.remove(key);
                }
            }

            Class<?> transformerClass = Class.forName(
                    "io.github.haswellcore.bootstrap.rfb.CoFHDeobfuscationProbeTransformer");
            Method rewrite = transformerClass.getDeclaredMethod("rewriteProbe", org.objectweb.asm.tree.MethodNode.class);
            rewrite.setAccessible(true);
            org.objectweb.asm.tree.MethodNode cofhProbe = new org.objectweb.asm.tree.MethodNode(
                    Opcodes.ACC_STATIC, "<clinit>", "()V", null, null);
            cofhProbe.instructions.add(new org.objectweb.asm.tree.FieldInsnNode(Opcodes.GETSTATIC,
                    "net/minecraft/launchwrapper/Launch", "classLoader",
                    "Lnet/minecraft/launchwrapper/LaunchClassLoader;"));
            cofhProbe.instructions.add(new org.objectweb.asm.tree.LdcInsnNode("net.minecraft.world.World"));
            cofhProbe.instructions.add(new org.objectweb.asm.tree.MethodInsnNode(Opcodes.INVOKEVIRTUAL,
                    "net/minecraft/launchwrapper/LaunchClassLoader", "getClassBytes",
                    "(Ljava/lang/String;)[B", false));
            boolean rewritten = Boolean.TRUE.equals(rewrite.invoke(null, cofhProbe));
            org.objectweb.asm.tree.MethodInsnNode replacement = null;
            for (org.objectweb.asm.tree.AbstractInsnNode instruction : cofhProbe.instructions.toArray()) {
                if (instruction instanceof org.objectweb.asm.tree.MethodInsnNode) {
                    replacement = (org.objectweb.asm.tree.MethodInsnNode) instruction;
                }
            }
            check("CoFH probe bytecode is redirected to the Forge-aware compatibility helper",
                    rewritten && replacement != null && replacement.getOpcode() == Opcodes.INVOKESTATIC
                            && "io/github/haswellcore/bootstrap/HaswellCoreRuntimeCompat".equals(replacement.owner)
                            && "getClassBytesForCoFHProbe".equals(replacement.name));

            org.objectweb.asm.tree.MethodNode unrelatedProbe = new org.objectweb.asm.tree.MethodNode(
                    Opcodes.ACC_STATIC, "<clinit>", "()V", null, null);
            unrelatedProbe.instructions.add(new org.objectweb.asm.tree.FieldInsnNode(Opcodes.GETSTATIC,
                    "net/minecraft/launchwrapper/Launch", "classLoader",
                    "Lnet/minecraft/launchwrapper/LaunchClassLoader;"));
            unrelatedProbe.instructions.add(new org.objectweb.asm.tree.LdcInsnNode("org.bukkit.World"));
            unrelatedProbe.instructions.add(new org.objectweb.asm.tree.MethodInsnNode(Opcodes.INVOKEVIRTUAL,
                    "net/minecraft/launchwrapper/LaunchClassLoader", "getClassBytes",
                    "(Ljava/lang/String;)[B", false));
            check("CoFH transformer leaves unrelated class-loader probes untouched",
                    !Boolean.TRUE.equals(rewrite.invoke(null, unrelatedProbe)));
        } finally {
            if (previousBlackboard == null) {
                Launch.blackboard = null;
            }
        }
    }

    private static void testNeiLoginStateRecoversMissingPlayerSave() {
        File fixtureRoot = null;
        boolean transformed = false;
        boolean missingSaveRecovered = false;
        boolean existingSaveReused = false;
        try {
            JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
            if (compiler == null) {
                throw new IllegalStateException("A JDK is required to compile the NEI login-state fixture");
            }

            fixtureRoot = Files.createTempDirectory("haswell-nei-login-state-").toFile();
            File sources = new File(fixtureRoot, "src");
            File classes = new File(fixtureRoot, "classes");
            File entityPlayerSource = writeFixtureSource(sources,
                    "net/minecraft/entity/player/EntityPlayer.java",
                    "package net.minecraft.entity.player;\n"
                    + "public class EntityPlayer {\n"
                    + "    private final String name;\n"
                    + "    public EntityPlayer(String name) { this.name = name; }\n"
                    + "    public String getCommandSenderName() { return name; }\n"
                    + "}\n");
            File entityPlayerMPSource = writeFixtureSource(sources,
                    "net/minecraft/entity/player/EntityPlayerMP.java",
                    "package net.minecraft.entity.player;\n"
                    + "public final class EntityPlayerMP extends EntityPlayer {\n"
                    + "    public EntityPlayerMP(String name) { super(name); }\n"
                    + "}\n");
            File playerSaveSource = writeFixtureSource(sources, "codechicken/nei/PlayerSave.java",
                    "package codechicken.nei;\n"
                    + "public final class PlayerSave {\n"
                    + "    public int actionChecks;\n"
                    + "    public boolean isActionEnabled(String name) {\n"
                    + "        actionChecks++;\n"
                    + "        return \"allowed\".equals(name);\n"
                    + "    }\n"
                    + "}\n");
            File serverConfigSource = writeFixtureSource(sources, "codechicken/nei/NEIServerConfig.java",
                    "package codechicken.nei;\n"
                    + "import java.util.HashMap;\n"
                    + "import java.util.Map;\n"
                    + "import net.minecraft.entity.player.EntityPlayer;\n"
                    + "public final class NEIServerConfig {\n"
                    + "    private static final Map<String, PlayerSave> saves = new HashMap<String, PlayerSave>();\n"
                    + "    public static int loadCount;\n"
                    + "    public static PlayerSave forPlayer(String username) { return saves.get(username); }\n"
                    + "    public static void loadPlayer(EntityPlayer player) {\n"
                    + "        loadCount++;\n"
                    + "        saves.put(player.getCommandSenderName(), new PlayerSave());\n"
                    + "    }\n"
                    + "    public static void clear() { saves.clear(); loadCount = 0; }\n"
                    + "}");
            File neiSphSource = writeFixtureSource(sources, "codechicken/nei/NEISPH.java",
                    "package codechicken.nei;\n"
                    + "import net.minecraft.entity.player.EntityPlayerMP;\n"
                    + "public final class NEISPH {\n"
                    + "    public int enabledActionCount;\n"
                    + "    private void sendLoginState(EntityPlayerMP player) {\n"
                    + "        PlayerSave playerSave = NEIServerConfig.forPlayer(player.getCommandSenderName());\n"
                    + "        if (playerSave.isActionEnabled(\"allowed\")) enabledActionCount++;\n"
                    + "    }\n"
                    + "    public void requestLoginInfo(EntityPlayerMP player) { sendLoginState(player); }\n"
                    + "}\n");
            compileFixtureSources(compiler, classes, System.getProperty("java.class.path"),
                    entityPlayerSource, entityPlayerMPSource, playerSaveSource, serverConfigSource, neiSphSource);

            File neiClassFile = new File(classes, "codechicken/nei/NEISPH.class");
            byte[] originalClass = Files.readAllBytes(neiClassFile.toPath());
            Class<?> handleClass = Class.forName("com.gtnewhorizons.retrofuturabootstrap.api.ClassNodeHandle");
            Object classNodeHandle = handleClass.getConstructor(byte[].class).newInstance((Object) originalClass);
            Class<?> transformerClass = Class.forName(
                    "io.github.haswellcore.bootstrap.rfb.NeiLoginStateTransformer");
            Object transformer = transformerClass.getDeclaredConstructor().newInstance();
            Method transformMethod = null;
            for (Method candidate : transformerClass.getMethods()) {
                if ("transformClassIfNeeded".equals(candidate.getName())
                        && candidate.getParameterTypes().length == 5) {
                    transformMethod = candidate;
                    break;
                }
            }
            if (transformMethod == null) {
                throw new NoSuchMethodException("RFB transformClassIfNeeded method not found");
            }
            transformed = Boolean.TRUE.equals(transformMethod.invoke(transformer,
                    new Object[] { null, null, null, "codechicken.nei.NEISPH", classNodeHandle }));
            if (transformed) {
                handleClass.getMethod("markDirty").invoke(classNodeHandle);
                byte[] transformedClass = (byte[]) handleClass.getMethod("computeBytes").invoke(classNodeHandle);
                if (transformedClass == null) {
                    throw new IllegalStateException("NEI transformer returned no class bytes");
                }
                Files.write(neiClassFile.toPath(), transformedClass);

                try (ChildFirstNeiFixtureClassLoader loader = new ChildFirstNeiFixtureClassLoader(
                        classes.toURI().toURL(), HaswellCoreCodeRegressionSelfTest.class.getClassLoader())) {
                    Class<?> configClass = loader.loadClass("codechicken.nei.NEIServerConfig");
                    configClass.getMethod("clear").invoke(null);
                    Class<?> playerClass = loader.loadClass("net.minecraft.entity.player.EntityPlayerMP");
                    Object player = playerClass.getConstructor(String.class).newInstance("RegressionPlayer");
                    Class<?> neiClass = loader.loadClass("codechicken.nei.NEISPH");
                    Object handler = neiClass.getDeclaredConstructor().newInstance();
                    Method requestLoginInfo = neiClass.getMethod("requestLoginInfo", playerClass);

                    requestLoginInfo.invoke(handler, player);
                    Object restoredSave = configClass.getMethod("forPlayer", String.class)
                            .invoke(null, "RegressionPlayer");
                    int firstLoadCount = configClass.getField("loadCount").getInt(null);
                    int actionCount = neiClass.getField("enabledActionCount").getInt(handler);
                    missingSaveRecovered = restoredSave != null && firstLoadCount == 1 && actionCount == 1;

                    requestLoginInfo.invoke(handler, player);
                    int secondLoadCount = configClass.getField("loadCount").getInt(null);
                    existingSaveReused = secondLoadCount == 1
                            && neiClass.getField("enabledActionCount").getInt(handler) == 2;
                }
            }
        } catch (Throwable failure) {
            failure.printStackTrace(System.err);
        } finally {
            deleteRecursively(fixtureRoot);
        }
        check("NEI REQUEST_LOGIN_INFO recreates a missing PlayerSave before the saved-action dereference",
                transformed && missingSaveRecovered);
        check("NEI login-state fallback leaves an existing PlayerSave intact on later requests",
                transformed && existingSaveReused);
    }

    private static void testCauldronEnvironmentModeUsesForgeDecision() throws Exception {
        String key = "fml.deobfuscatedEnvironment";
        Map<String, Object> previousBlackboard = Launch.blackboard;
        Map<String, Object> blackboard = previousBlackboard;
        if (blackboard == null) {
            blackboard = new HashMap<String, Object>();
            Launch.blackboard = blackboard;
        }
        boolean hadPrevious = blackboard.containsKey(key);
        Object previousDecision = blackboard.get(key);
        Field cachedMode = CauldronUtils.class.getDeclaredField("deobfuscated");
        cachedMode.setAccessible(true);
        boolean previousCachedMode = cachedMode.getBoolean(null);

        try {
            // Simulate a stale earlier class-byte probe: an authoritative runtime-obfuscated
            // decision must override it before NetHandlerPlayServer initializes its field updater.
            cachedMode.setBoolean(null, true);
            blackboard.put(key, Boolean.FALSE);
            check("Cauldron field-name probe follows Forge's obfuscated decision despite a stale MCP-resource result",
                    !CauldronUtils.deobfuscatedEnvironment() && !cachedMode.getBoolean(null));

            cachedMode.setBoolean(null, false);
            blackboard.put(key, Boolean.TRUE);
            check("Cauldron field-name probe follows Forge's deobfuscated-workspace decision",
                    CauldronUtils.deobfuscatedEnvironment());

            blackboard.remove(key);
            cachedMode.setBoolean(null, false);
            LaunchClassLoader launchLoader = (LaunchClassLoader) CauldronUtils.class.getClassLoader();
            boolean legacyProbeResult = launchLoader.getClassBytes("net.minecraft.world.World") != null;
            check("Cauldron retains the legacy class-byte fallback when Forge has not published a mode",
                    CauldronUtils.deobfuscatedEnvironment() == legacyProbeResult);
        } finally {
            cachedMode.setBoolean(null, previousCachedMode);
            if (previousBlackboard == null) {
                Launch.blackboard = null;
            } else if (hadPrevious) {
                blackboard.put(key, previousDecision);
            } else {
                blackboard.remove(key);
            }
        }
    }

    private static void testServerIconResolvesBesideServerJar() throws Exception {
        Path temporaryRoot = Files.createTempDirectory("haswell-server-icon-");
        try {
            Path serverDirectory = Files.createDirectories(temporaryRoot.resolve("server"));
            Path libraryRoot = Files.createDirectories(serverDirectory.resolve("libraries"));
            Path serverJar = Files.createFile(serverDirectory.resolve("server.jar"));
            Path unrelatedWorkingDirectory = Files.createDirectories(temporaryRoot.resolve("wrapper-cwd"));
            checkEquals("library root for a runnable jar is beside that jar",
                    libraryRoot.toAbsolutePath().normalize(),
                    LibraryManager.resolveLibraryRoot(serverJar, unrelatedWorkingDirectory));
            Path explodedClasses = Files.createDirectories(temporaryRoot.resolve("classes"));
            checkEquals("exploded classes use the working directory libraries folder",
                    unrelatedWorkingDirectory.resolve("libraries").toAbsolutePath().normalize(),
                    LibraryManager.resolveLibraryRoot(explodedClasses, unrelatedWorkingDirectory));
            Path resolved = LibraryManager.resolveServerDirectory(libraryRoot, unrelatedWorkingDirectory);
            checkEquals("server files resolve beside the server jar rather than the wrapper CWD",
                    serverDirectory.toAbsolutePath().normalize(), resolved);
            checkEquals("default server icon uses the jar-adjacent path when neither location has an icon",
                    serverDirectory.resolve("server-icon.png").toFile(),
                    LibraryManager.resolveServerIconFile(libraryRoot, unrelatedWorkingDirectory));

            Path legacyIcon = unrelatedWorkingDirectory.resolve("server-icon.png");
            Files.write(legacyIcon, new byte[] { 1 });
            checkEquals("existing CWD icon remains a fallback when no jar-adjacent icon exists",
                    legacyIcon.toFile(), LibraryManager.resolveServerIconFile(libraryRoot, unrelatedWorkingDirectory));

            Path jarIcon = serverDirectory.resolve("server-icon.png");
            Files.write(jarIcon, new byte[] { 2 });
            checkEquals("jar-adjacent icon takes priority when both locations exist",
                    jarIcon.toFile(), LibraryManager.resolveServerIconFile(libraryRoot, unrelatedWorkingDirectory));

            Path developmentDirectory = Files.createDirectories(temporaryRoot.resolve("development"));
            Path developmentClasses = Files.createDirectories(temporaryRoot.resolve("classes"));
            Path developmentLibraries = LibraryManager.resolveLibraryRoot(developmentClasses, developmentDirectory);
            checkEquals("exploded classes resolve libraries and server files to the working directory",
                    developmentDirectory.toAbsolutePath().normalize(),
                    LibraryManager.resolveServerDirectory(developmentLibraries, developmentDirectory));
        } finally {
            deleteRecursively(temporaryRoot.toFile());
        }
    }

    private static void testWorldTickCachesAreClearedOnUnload() throws Exception {
        Map<String, net.minecraftforge.cauldron.TileEntityCache> originalTileCaches =
                CauldronHooks.tileEntityCache.get(net.minecraft.tileentity.TileEntity.class);
        Map<String, net.minecraftforge.cauldron.SushchestvoCache> originalEntityCaches =
                CauldronHooks.sushchestvoCache.get(net.minecraft.entity.Entity.class);
        String unloadedWorld = "haswell-regression-unloaded-world";
        String retainedWorld = "haswell-regression-retained-world";
        Map<String, net.minecraftforge.cauldron.TileEntityCache> tileCaches =
                new HashMap<String, net.minecraftforge.cauldron.TileEntityCache>();
        tileCaches.put(unloadedWorld, null);
        Map<String, net.minecraftforge.cauldron.SushchestvoCache> entityCaches =
                new HashMap<String, net.minecraftforge.cauldron.SushchestvoCache>();
        entityCaches.put(unloadedWorld, null);
        entityCaches.put(retainedWorld, null);
        try {
            CauldronHooks.tileEntityCache.put(net.minecraft.tileentity.TileEntity.class, tileCaches);
            CauldronHooks.sushchestvoCache.put(net.minecraft.entity.Entity.class, entityCaches);
            Method clear = CauldronHooks.class.getDeclaredMethod("clearWorldTickCaches", String.class);
            clear.setAccessible(true);
            clear.invoke(null, unloadedWorld.toUpperCase(Locale.ROOT));

            check("world unload clears its tile caches and prunes empty class maps",
                    !CauldronHooks.tileEntityCache.containsKey(net.minecraft.tileentity.TileEntity.class));
            check("world unload clears only matching entity caches and retains other worlds",
                    CauldronHooks.sushchestvoCache.get(net.minecraft.entity.Entity.class) == entityCaches
                            && !entityCaches.containsKey(unloadedWorld) && entityCaches.containsKey(retainedWorld));
        } finally {
            CauldronHooks.tileEntityCache.remove(net.minecraft.tileentity.TileEntity.class);
            CauldronHooks.sushchestvoCache.remove(net.minecraft.entity.Entity.class);
            if (originalTileCaches != null) {
                CauldronHooks.tileEntityCache.put(net.minecraft.tileentity.TileEntity.class, originalTileCaches);
            }
            if (originalEntityCaches != null) {
                CauldronHooks.sushchestvoCache.put(net.minecraft.entity.Entity.class, originalEntityCaches);
            }
        }
    }

    private static void testChunkKeySetPreservesVanillaSetContract() throws Exception {
        String providerResource = "net/minecraft/world/gen/ChunkProviderServer.class";
        java.util.Enumeration<java.net.URL> providerClasses = HaswellCoreCodeRegressionSelfTest.class
                .getClassLoader().getResources(providerResource);
        final boolean[] foundCompatibilityField = new boolean[1];
        final boolean[] compatibleFieldDescriptor = new boolean[1];
        while (providerClasses.hasMoreElements()) {
            InputStream classBytes = providerClasses.nextElement().openStream();
            try {
                new ClassReader(classBytes).accept(new ClassVisitor(Opcodes.ASM5) {
                    @Override
                    public org.objectweb.asm.FieldVisitor visitField(int access, String name,
                            String descriptor, String signature, Object value) {
                        if ("chunksToUnload".equals(name)) {
                            foundCompatibilityField[0] = true;
                            compatibleFieldDescriptor[0] |= "Ljava/util/Set;".equals(descriptor);
                        }
                        return null;
                    }
                }, ClassReader.SKIP_CODE | ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
            } finally {
                classBytes.close();
            }
        }
        check("ChunkProviderServer keeps the Forge Set field descriptor",
                foundCompatibilityField[0] && compatibleFieldDescriptor[0]);

        int[][] coordinates = new int[][]{
                {0, 0}, {5, 7}, {-5, -7}, {123456, -654321},
                {-1875000, 1875000}, {1875000, -1875000},
                {Integer.MIN_VALUE, Integer.MAX_VALUE}, {Integer.MAX_VALUE, Integer.MIN_VALUE}
        };
        for (int[] coordinate : coordinates) {
            int x = coordinate[0];
            int z = coordinate[1];
            long vanillaKey = ChunkCoordIntPair.chunkXZ2Int(x, z);
            long longHashKey = LongHash.toLong(x, z);
            ChunkKeySet queue = new ChunkKeySet();

            check("ChunkKeySet adds an unboxed coordinate", queue.add(x, z));
            check("ChunkKeySet finds an unboxed coordinate", queue.contains(x, z));
            check("ChunkKeySet Set view finds the matching vanilla long key",
                    queue.contains(Long.valueOf(vanillaKey)));
            check("ChunkKeySet rejects duplicate vanilla-key insertion",
                    !queue.add(Long.valueOf(vanillaKey)));

            Iterator<Long> iterator = queue.iterator();
            boolean iteratorMatches = iterator.hasNext()
                    && iterator.next().longValue() == vanillaKey
                    && !iterator.hasNext();
            if (iteratorMatches) {
                iterator.remove();
            }
            check("ChunkKeySet iterator exposes vanilla keys and removes from the queue",
                    iteratorMatches && queue.isEmpty());

            check("ChunkKeySet Set.add(Long) shares the unboxed coordinate key",
                    queue.add(Long.valueOf(vanillaKey)) && queue.contains(x, z));
            check("ChunkKeySet popFirst maps Set.add(Long) to LongHash encoding",
                    queue.popFirst() == longHashKey && queue.isEmpty());

            check("ChunkKeySet removes a vanilla Set<Long> key",
                    queue.add(Long.valueOf(vanillaKey))
                            && queue.remove(Long.valueOf(vanillaKey)) && queue.isEmpty());
            check("ChunkKeySet removes an unboxed coordinate",
                    queue.add(x, z));
            queue.remove(x, z);
            check("ChunkKeySet coordinate remove empties the queue", queue.isEmpty());

            check("ChunkKeySet popFirst preserves the internal LongHash coordinate encoding",
                    queue.add(x, z) && queue.popFirst() == longHashKey && queue.isEmpty());
            check("ChunkKeySet follows Set null lookup semantics",
                    !queue.contains(null) && !queue.remove(null));
            boolean nullAddRejected = false;
            try {
                queue.add((Long) null);
            } catch (NullPointerException expected) {
                nullAddRejected = true;
            }
            check("ChunkKeySet rejects a null Set element", nullAddRejected);
        }
    }

    private static void testVersionInfoResourceExtraction() throws Exception {
        Class<?> extractor = Class.forName("net.minecraftforge.cauldron.VersionInfo$ResourceExtractor");
        Method copy = extractor.getDeclaredMethod("copy", InputStream.class, File.class, String.class);
        copy.setAccessible(true);

        File destination = File.createTempFile("haswell-version-extract-", ".bin");
        byte[] expected = "resource contents".getBytes("UTF-8");
        TrackingInputStream input = new TrackingInputStream(expected);
        try {
            copy.invoke(null, input, destination, "/test-resource");
            check("VersionInfo extraction copies bytes and closes its input stream",
                    input.closed && java.util.Arrays.equals(expected,
                            java.nio.file.Files.readAllBytes(destination.toPath())));

            byte[] previous = "keep existing file".getBytes("UTF-8");
            java.nio.file.Files.write(destination.toPath(), previous);
            Throwable missingResource = null;
            try {
                copy.invoke(null, new Object[]{null, destination, "/missing-resource"});
            } catch (InvocationTargetException expectedFailure) {
                missingResource = expectedFailure.getCause();
            }
            check("VersionInfo rejects a missing resource without truncating the destination",
                    missingResource instanceof java.io.FileNotFoundException
                            && java.util.Arrays.equals(previous,
                                    java.nio.file.Files.readAllBytes(destination.toPath())));

            FailingInputStream failingInput = new FailingInputStream();
            Throwable copyFailure = null;
            try {
                copy.invoke(null, failingInput, destination, "/failing-resource");
            } catch (InvocationTargetException expectedFailure) {
                copyFailure = expectedFailure.getCause();
            }
            check("VersionInfo copy failure preserves the previous destination and closes the stream",
                    copyFailure instanceof IOException && failingInput.closed
                            && java.util.Arrays.equals(previous,
                                    java.nio.file.Files.readAllBytes(destination.toPath())));

            Path symlinkDirectory = java.nio.file.Files.createTempDirectory("haswell-version-symlink-");
            try {
                Path realDestination = symlinkDirectory.resolve("real-library.jar");
                Path linkedDestination = symlinkDirectory.resolve("linked-library.jar");
                java.nio.file.Files.write(realDestination, "old library".getBytes(StandardCharsets.UTF_8));
                java.nio.file.Files.createSymbolicLink(linkedDestination, realDestination.getFileName());
                byte[] replacement = "complete library".getBytes(StandardCharsets.UTF_8);
                copy.invoke(null, new TrackingInputStream(replacement), linkedDestination.toFile(),
                        "/linked-library.jar");
                check("VersionInfo extraction updates the target without replacing its symlink",
                        java.nio.file.Files.isSymbolicLink(linkedDestination)
                                && java.util.Arrays.equals(replacement,
                                        java.nio.file.Files.readAllBytes(realDestination)));
            } finally {
                deleteRecursively(symlinkDirectory.toFile());
            }
        } finally {
            destination.delete();
        }
    }

    private static void testWorldGuardReloadAndRegistrationDispatch() throws Exception {
        Plugin oldPlugin = fakePlugin("WorldGuard-old");
        Plugin reloadedPlugin = fakePlugin("WorldGuard");
        HandlerList staleHandlers = new HandlerList();
        setStaticField("wgPlugin", oldPlugin);
        setStaticField("mBreakList", staleHandlers);
        setStaticField("bridgeFailed", Boolean.FALSE);

        check("bridge is usable while bound to its current plugin", invokeBoolean("bridgeUsableFor",
                new Class<?>[]{Plugin.class}, oldPlugin));
        check("a replacement plugin instance invalidates the stale bridge", !invokeBoolean("bridgeUsableFor",
                new Class<?>[]{Plugin.class}, reloadedPlugin));
        check("WorldGuard reload re-resolves the bridge against the new instance", invokeBoolean("ensureBridgeFor",
                new Class<?>[]{Plugin.class}, reloadedPlugin));
        HandlerList activeHandlers = (HandlerList) getStaticField("mBreakList");
        check("reload replaces the old HandlerList", activeHandlers == BreakBlockEvent.getHandlerList()
                && activeHandlers != staleHandlers);
        check("rebound bridge accepts only the new plugin identity", invokeBoolean("bridgeUsableFor",
                new Class<?>[]{Plugin.class}, reloadedPlugin));

        final CountingListener listener = new CountingListener();
        final int[] foreignCalls = new int[1];
        Plugin foreignPlugin = fakePlugin("AnotherPlugin");
        activeHandlers.register(new RegisteredListener(listener, new EventExecutor() {
            @Override
            public void execute(Listener target, Event event) {
                ((CountingListener) target).onBreak((BreakBlockEvent) event);
            }
        }, EventPriority.LOW, reloadedPlugin, false));
        activeHandlers.register(new RegisteredListener(listener, new EventExecutor() {
            @Override
            public void execute(Listener target, Event event) {
                ((CountingListener) target).onDelegate((DelegateEvent) event);
            }
        }, EventPriority.NORMAL, reloadedPlugin, false));
        activeHandlers.register(new RegisteredListener(listener, new EventExecutor() {
            @Override
            public void execute(Listener target, Event event) {
                foreignCalls[0]++;
            }
        }, EventPriority.NORMAL, foreignPlugin, false));

        BreakBlockEvent probe = new BreakBlockEvent(null, new Cause(), null);
        Method query = HaswellCoreProtection.class.getDeclaredMethod("query", Object.class, HandlerList.class);
        query.setAccessible(true);
        Object permitted = query.invoke(null, probe, activeHandlers);
        check("probe runs each WorldGuard registration exactly once",
                listener.breakCalls == 1 && listener.delegateCalls == 1);
        check("probe is not delivered to registrations owned by another plugin", foreignCalls[0] == 0);
        check("probe remains silent and marked synthetic", probe.isSilent() && probe.isSynthetic());
        check("uncancelled WorldGuard probe reports permitted", Boolean.TRUE.equals(permitted));

        HandlerList cancellationHandlers = new HandlerList();
        final int[] ignoredCancelledCalls = new int[1];
        final int[] acceptedCancelledCalls = new int[1];
        cancellationHandlers.register(new RegisteredListener(listener, new EventExecutor() {
            @Override
            public void execute(Listener target, Event event) {
                ((DelegateEvent) event).setCancelled(true);
            }
        }, EventPriority.LOW, reloadedPlugin, false));
        cancellationHandlers.register(new RegisteredListener(listener, new EventExecutor() {
            @Override
            public void execute(Listener target, Event event) {
                ignoredCancelledCalls[0]++;
            }
        }, EventPriority.NORMAL, reloadedPlugin, true));
        cancellationHandlers.register(new RegisteredListener(listener, new EventExecutor() {
            @Override
            public void execute(Listener target, Event event) {
                acceptedCancelledCalls[0]++;
            }
        }, EventPriority.HIGH, reloadedPlugin, false));
        Object denied = query.invoke(null, new BreakBlockEvent(null, new Cause(), null), cancellationHandlers);
        check("ignoreCancelled is honored by RegisteredListener dispatch", ignoredCancelledCalls[0] == 0
                && acceptedCancelledCalls[0] == 1);
        check("cancelled WorldGuard probe reports denied", Boolean.FALSE.equals(denied));

        check("unloading WorldGuard clears stale bridge state", !invokeBoolean("ensureBridgeFor",
                new Class<?>[]{Plugin.class}, (Object) null)
                && getStaticField("mBreakList") == null && getStaticField("wgPlugin") == null);
    }

    private static void testWorldGuardBridgeUsesPluginClassLoader() throws Exception {
        Method resetBridge = HaswellCoreProtection.class.getDeclaredMethod("resetBridge");
        resetBridge.setAccessible(true);
        resetBridge.invoke(null);

        String causeResource = "com/sk89q/worldguard/bukkit/cause/Cause.class";
        java.net.URL causeResourceUrl = ClassLoader.getSystemResource(causeResource);
        if (causeResourceUrl == null || !causeResourceUrl.toExternalForm().endsWith(causeResource)) {
            throw new IllegalStateException("WorldGuard test fixture resource not found: " + causeResourceUrl);
        }
        java.net.URL classesRoot = new java.net.URL(causeResourceUrl.toExternalForm()
                .substring(0, causeResourceUrl.toExternalForm().length() - causeResource.length()));
        try (ChildFirstWorldGuardClassLoader isolatedLoader = new ChildFirstWorldGuardClassLoader(
                classesRoot, HaswellCoreCodeRegressionSelfTest.class.getClassLoader())) {
            Plugin isolatedWorldGuard = fakePlugin("WorldGuard-isolated", isolatedLoader);
            boolean resolved = invokeBoolean("ensureBridgeFor", new Class<?>[]{Plugin.class}, isolatedWorldGuard);
            Class<?> isolatedBreakEvent = Class.forName(
                    "com.sk89q.worldguard.bukkit.event.block.BreakBlockEvent", true, isolatedLoader);
            Object isolatedHandlers = isolatedBreakEvent.getMethod("getHandlerList").invoke(null);
            check("WorldGuard bridge initializes with the active plugin classloader", resolved);
            check("WorldGuard event class is loaded by the active plugin classloader",
                    isolatedBreakEvent.getClassLoader() == isolatedLoader);
            check("WorldGuard bridge retains the active plugin's HandlerList",
                    getStaticField("mBreakList") == isolatedHandlers);
        } finally {
            resetBridge.invoke(null);
        }
    }

    private static void testProtectionChecksGateOffThreadCalls() throws Exception {
        Field serverField = Bukkit.class.getDeclaredField("server");
        serverField.setAccessible(true);
        Server previousServer = (Server) serverField.get(null);
        Class<?> configType = Class.forName("io.github.haswellcore.HaswellCoreConfigs");
        Object configs = configType.getField("configs").get(null);
        Field enabledField = configType.getField("haswell_protection_enabled");
        Field cacheField = configType.getField("haswell_protection_cache");
        boolean previousEnabled = enabledField.getBoolean(configs);
        boolean previousCache = cacheField.getBoolean(configs);
        final int[] primaryThreadChecks = new int[1];
        Server workerThreadServer = (Server) Proxy.newProxyInstance(Server.class.getClassLoader(),
                new Class<?>[]{Server.class}, new InvocationHandler() {
                    @Override
                    public Object invoke(Object proxy, Method method, Object[] args) {
                        if ("isPrimaryThread".equals(method.getName())) {
                            primaryThreadChecks[0]++;
                            return Boolean.FALSE;
                        }
                        if ("getLogger".equals(method.getName())) {
                            return Logger.getLogger("HaswellCoreProtectionThreadSelfTest");
                        }
                        return defaultProxyValue(method.getReturnType());
                    }
                });
        try {
            enabledField.setBoolean(configs, true);
            cacheField.setBoolean(configs, false);
            serverField.set(null, workerThreadServer);

            checkProtectionCall("canBreak fails open off the primary thread", new ProtectionCall() {
                @Override
                public boolean call() {
                    return invokeProtection("canBreak", null, null, 1, 2, 3);
                }
            });
            checkProtectionCall("canPlace fails open off the primary thread", new ProtectionCall() {
                @Override
                public boolean call() {
                    return invokeProtection("canPlace", null, null, 1, 2, 3);
                }
            });
            checkProtectionCall("canInteract fails open off the primary thread", new ProtectionCall() {
                @Override
                public boolean call() {
                    return invokeProtection("canInteract", null, null, 1, 2, 3);
                }
            });
            checkProtectionCall("canDamage permits a null victim", new ProtectionCall() {
                @Override
                public boolean call() {
                    return invokeProtection("canDamage", null, null);
                }
            });
            check("each non-null block-protection query checks the primary thread", primaryThreadChecks[0] == 3);
        } finally {
            serverField.set(null, previousServer);
            enabledField.setBoolean(configs, previousEnabled);
            cacheField.setBoolean(configs, previousCache);
        }
    }

    private static boolean invokeProtection(String name, Object... args) {
        for (Method method : HaswellCoreProtection.class.getMethods()) {
            if (name.equals(method.getName()) && method.getParameterTypes().length == args.length) {
                try {
                    return Boolean.TRUE.equals(method.invoke(null, args));
                } catch (InvocationTargetException failure) {
                    throw new IllegalStateException(failure.getCause());
                } catch (IllegalAccessException failure) {
                    throw new IllegalStateException(failure);
                }
            }
        }
        throw new IllegalStateException("Protection API method not found: " + name);
    }

    private interface ProtectionCall {
        boolean call();
    }

    private static void checkProtectionCall(String label, ProtectionCall call) {
        boolean result = false;
        Throwable failure = null;
        try {
            result = call.call();
        } catch (Throwable thrown) {
            failure = thrown;
        }
        check(label, failure == null && result);
        if (failure != null) {
            failure.printStackTrace(System.err);
        }
    }

    @SuppressWarnings("unchecked")
    private static <T> T allocateWithoutConstructor(Class<T> type) throws Exception {
        Class<?> unsafeType = Class.forName("sun.misc.Unsafe");
        Field singleton = unsafeType.getDeclaredField("theUnsafe");
        singleton.setAccessible(true);
        Object unsafe = singleton.get(null);
        return (T) unsafeType.getMethod("allocateInstance", Class.class).invoke(unsafe, type);
    }

    private static void testDummyPluginLoaderReturnsEmptyListenerMap() {
        HaswellCoreModContainer container = new HaswellCoreModContainer();
        Map<?, ?> listeners = container.getPluginLoader().createRegisteredListeners(new Listener() { }, container);
        check("dummy plugin loader returns an empty listener map rather than null",
                listeners != null && listeners.isEmpty());
    }

    private static void testModPluginSaveResourcePreservesTargetsOnFailure() {
        Field bukkitServerField = null;
        Server previousServer = null;
        File dataFolder = null;
        File partialDataFolder = null;
        File existingDataFolder = null;
        File symlinkDataFolder = null;
        TrackingInputStream resource = new TrackingInputStream(new byte[] { 1, 2, 3 });
        try {
            bukkitServerField = Bukkit.class.getDeclaredField("server");
            bukkitServerField.setAccessible(true);
            previousServer = (Server) bukkitServerField.get(null);
            final java.util.logging.Logger logger =
                    java.util.logging.Logger.getLogger("HaswellCoreSaveResourceProbe");
            Server testServer = (Server) Proxy.newProxyInstance(Server.class.getClassLoader(),
                    new Class<?>[] { Server.class }, new InvocationHandler() {
                        @Override
                        public Object invoke(Object proxy, Method method, Object[] args) {
                            if ("getLogger".equals(method.getName())) return logger;
                            return defaultProxyValue(method.getReturnType());
                        }
                    });
            bukkitServerField.set(null, testServer);

            String name = "HCCoreSaveResourceProbe" + Long.toHexString(System.nanoTime());
            SaveResourceProbePlugin plugin = new SaveResourceProbePlugin(name, resource);
            dataFolder = plugin.getDataFolder();
            File destinationDirectory = new File(dataFolder, "target-is-a-directory");
            boolean directoryReady = destinationDirectory.mkdirs() || destinationDirectory.isDirectory();
            check("saveResource regression fixture creates an unopenable destination", directoryReady);
            if (directoryReady) {
                plugin.saveResource("target-is-a-directory", true);
            }
            check("saveResource closes its resource stream when the destination cannot be replaced",
                    resource.closed);

            FailingInputStream partialResource = new FailingInputStream();
            SaveResourceProbePlugin partialPlugin = new SaveResourceProbePlugin(
                    "HCCorePartialResourceProbe" + Long.toHexString(System.nanoTime()), partialResource);
            partialDataFolder = partialPlugin.getDataFolder();
            File partialTarget = new File(partialDataFolder, "nested/partial.yml");
            partialPlugin.saveResource("nested/partial.yml", true);
            check("saveResource removes a partial file after a resource read failure",
                    partialResource.closed && !partialTarget.exists());

            FailingInputStream failingReplacement = new FailingInputStream();
            SaveResourceProbePlugin replacingPlugin = new SaveResourceProbePlugin(
                    "HCCoreExistingResourceProbe" + Long.toHexString(System.nanoTime()), failingReplacement);
            existingDataFolder = replacingPlugin.getDataFolder();
            File existingTarget = new File(existingDataFolder, "nested/existing.yml");
            File existingParent = existingTarget.getParentFile();
            boolean existingDirectoryReady = existingParent.mkdirs() || existingParent.isDirectory();
            check("saveResource replacement fixture creates its parent directory", existingDirectoryReady);
            byte[] originalContents = "existing-config".getBytes(StandardCharsets.UTF_8);
            if (existingDirectoryReady) {
                Files.write(existingTarget.toPath(), originalContents);
                replacingPlugin.saveResource("nested/existing.yml", true);
            }
            check("saveResource preserves the previous target when replacement input fails",
                    existingDirectoryReady && failingReplacement.closed && existingTarget.isFile()
                            && java.util.Arrays.equals(originalContents, Files.readAllBytes(existingTarget.toPath())));

            TrackingInputStream symlinkResource = new TrackingInputStream("symlink resource".getBytes(StandardCharsets.UTF_8));
            SaveResourceProbePlugin symlinkPlugin = new SaveResourceProbePlugin(
                    "HCCoreSymlinkResourceProbe" + Long.toHexString(System.nanoTime()), symlinkResource);
            symlinkDataFolder = symlinkPlugin.getDataFolder();
            File symlinkParent = new File(symlinkDataFolder, "nested");
            Files.createDirectories(symlinkParent.toPath());
            Path realTarget = new File(symlinkParent, "real.yml").toPath();
            Path linkedTarget = new File(symlinkParent, "linked.yml").toPath();
            Files.write(realTarget, "old symlink resource".getBytes(StandardCharsets.UTF_8));
            Files.createSymbolicLink(linkedTarget, realTarget.getFileName());
            symlinkPlugin.saveResource("nested/linked.yml", true);
            check("mod-plugin resource replacement updates a symlink target without replacing the link",
                    symlinkResource.closed && Files.isSymbolicLink(linkedTarget)
                            && "symlink resource".equals(
                                    new String(Files.readAllBytes(realTarget), StandardCharsets.UTF_8)));
        } catch (Throwable failure) {
            check("saveResource keeps resource streams and target files safe on failure", false);
            failure.printStackTrace(System.err);
        } finally {
            if (bukkitServerField != null) {
                try {
                    bukkitServerField.set(null, previousServer);
                } catch (IllegalAccessException ignored) {
                }
            }
            deleteRecursively(dataFolder);
            deleteRecursively(partialDataFolder);
            deleteRecursively(existingDataFolder);
            deleteRecursively(symlinkDataFolder);
        }
    }

    private static void testModPluginLateServerAndDisableCleanup() throws Exception {
        Field bukkitServerField = Bukkit.class.getDeclaredField("server");
        bukkitServerField.setAccessible(true);
        Server previousServer = (Server) bukkitServerField.get(null);
        File dataFolder = null;
        try {
            bukkitServerField.set(null, null);
            String name = "HCCoreLifecycleProbe" + Long.toHexString(System.nanoTime());
            LifecycleProbePlugin plugin = new LifecycleProbePlugin(name);
            dataFolder = plugin.getDataFolder();

            final Map<String, Integer> calls = new HashMap<String, Integer>();
            final PluginManager manager = recordingProxy(PluginManager.class, calls, "manager:");
            final BukkitScheduler scheduler = recordingProxy(BukkitScheduler.class, calls, "scheduler:");
            final ServicesManager services = recordingProxy(ServicesManager.class, calls, "services:");
            final Messenger messenger = recordingProxy(Messenger.class, calls, "messenger:");
            Server lateServer = (Server) Proxy.newProxyInstance(Server.class.getClassLoader(),
                    new Class<?>[]{Server.class}, new InvocationHandler() {
                        @Override
                        public Object invoke(Object proxy, Method method, Object[] args) {
                            if ("getPluginManager".equals(method.getName())) return manager;
                            if ("getScheduler".equals(method.getName())) return scheduler;
                            if ("getServicesManager".equals(method.getName())) return services;
                            if ("getMessenger".equals(method.getName())) return messenger;
                            if ("getLogger".equals(method.getName())) {
                                return java.util.logging.Logger.getLogger("HaswellCoreLifecycleProbe");
                            }
                            return defaultProxyValue(method.getReturnType());
                        }
                    });
            bukkitServerField.set(null, lateServer);

            check("mod plugin resolves Bukkit server initialized after its constructor",
                    plugin.getServer() == lateServer);

            final Listener listener = new Listener() { };
            HandlerList handlers = BreakBlockEvent.getHandlerList();
            handlers.register(new RegisteredListener(listener, new EventExecutor() {
                @Override
                public void execute(Listener target, Event event) {
                    // The handler is only a marker for unregisterAll(plugin).
                }
            }, EventPriority.NORMAL, plugin, false));

            plugin.getPluginLoader().enablePlugin(plugin);
            plugin.getPluginLoader().disablePlugin(plugin);

            check("mod plugin loader fires enable and disable lifecycle events",
                    count(calls, "event:PluginEnableEvent") == 1
                            && count(calls, "event:PluginDisableEvent") == 1);
            check("mod plugin disable invokes the callback and clears enabled state",
                    plugin.disableCalls == 1 && !plugin.isEnabled());
            check("mod plugin disable cancels its scheduler tasks",
                    count(calls, "scheduler:cancelTasks") == 1);
            check("mod plugin disable unregisters services",
                    count(calls, "services:unregisterAll") == 1);
            check("mod plugin disable unregisters incoming and outgoing channels",
                    count(calls, "messenger:unregisterIncomingPluginChannel") == 1
                            && count(calls, "messenger:unregisterOutgoingPluginChannel") == 1);
            boolean listenerStillRegistered = false;
            for (RegisteredListener registered : handlers.getRegisteredListeners()) {
                if (registered.getPlugin() == plugin) {
                    listenerStillRegistered = true;
                    break;
                }
            }
            check("mod plugin disable unregisters its event listeners", !listenerStillRegistered);
        } finally {
            bukkitServerField.set(null, previousServer);
            deleteRecursively(dataFolder);
        }
    }

    private static void testModPluginDataFolderTracksLateServerOptions() throws Exception {
        Field optionsField = MinecraftServer.class.getDeclaredField("options");
        optionsField.setAccessible(true);
        Object previousOptions = optionsField.get(null);
        File temporaryRoot = Files.createTempDirectory("haswell-mod-plugin-folder-").toFile();
        File earlyFolder = null;
        try {
            // A mod plugin instance can be constructed before MinecraftServer parses options.
            optionsField.set(null, null);
            String name = "HCCoreFolderProbe" + Long.toHexString(System.nanoTime());
            LifecycleProbePlugin plugin = new LifecycleProbePlugin(name);
            earlyFolder = plugin.getDataFolder();
            plugin.getConfig().set("loaded-before-options", Boolean.TRUE);
            plugin.saveConfig();

            File configuredPlugins = new File(temporaryRoot, "custom-plugins");
            joptsimple.OptionParser parser = new joptsimple.OptionParser();
            parser.accepts("plugins").withRequiredArg().ofType(File.class)
                    .defaultsTo(new File(temporaryRoot, "default-plugins"));
            Object configuredOptions = parser.parse("--plugins", configuredPlugins.getAbsolutePath());
            optionsField.set(null, configuredOptions);

            File expectedFolder = new File(configuredPlugins, name);
            File actualFolder = plugin.getDataFolder();
            check("mod plugin switches from its early fallback to the parsed --plugins folder",
                    expectedFolder.getAbsoluteFile().equals(actualFolder.getAbsoluteFile()));
            check("mod plugin invalidates config loaded from its old data folder",
                    !plugin.getConfig().contains("loaded-before-options"));

            plugin.getConfig().set("loaded-after-options", Boolean.TRUE);
            plugin.saveConfig();
            check("mod plugin config is written under the configured plugin folder",
                    new File(expectedFolder, "config.yml").isFile());
        } catch (Throwable failure) {
            check("mod plugin follows server options parsed after its constructor", false);
            failure.printStackTrace(System.err);
        } finally {
            optionsField.set(null, previousOptions);
            deleteRecursively(earlyFolder);
            deleteRecursively(temporaryRoot);
        }
    }

    private static void testCopyResourceCreatesParentDirectories() throws Exception {
        File temporaryRoot = Files.createTempDirectory("haswell-resource-copy-").toFile();
        File target = new File(temporaryRoot, "nested/config/bukkit.yml");
        try {
            boolean copied = HaswellCoreFiles.copyResource("configurations/bukkit.yml", target);
            check("bundled config copy creates missing parent directories",
                    copied && target.isFile() && target.length() > 0L);
            byte[] originalContents = Files.readAllBytes(target.toPath());
            check("resource copy leaves an existing target untouched",
                    !HaswellCoreFiles.copyResource("configurations/bukkit.yml", target)
                            && java.util.Arrays.equals(originalContents, Files.readAllBytes(target.toPath())));
            check("resource copy rejects null and empty classpath paths without throwing",
                    !HaswellCoreFiles.copyResource(null, new File(temporaryRoot, "missing.yml"))
                            && !HaswellCoreFiles.copyResource("", new File(temporaryRoot, "empty-path.yml")));
        } finally {
            deleteRecursively(temporaryRoot);
        }
    }

    private static void testTracingLoggerHandlesShortStacks() {
        boolean previous = HaswellCoreConfigs.configs.haswell_logging_logStdOutCaller;
        try {
            HaswellCoreConfigs.configs.haswell_logging_logStdOutCaller = true;
            HaswellCoreTracingLoggerOutputStream stream =
                    new HaswellCoreTracingLoggerOutputStream(
                            org.apache.logging.log4j.LogManager.getLogger("HaswellCoreShortStackSelfTest"),
                            org.apache.logging.log4j.Level.OFF);
            byte[] message = "short stack probe".getBytes(StandardCharsets.UTF_8);
            stream.write(message, 0, message.length);
            stream.flush();
            check("tracing logger falls back safely when the caller stack is shorter than its configured depth", true);
        } catch (Throwable failure) {
            check("tracing logger falls back safely when the caller stack is shorter than its configured depth", false);
            failure.printStackTrace(System.err);
        } finally {
            HaswellCoreConfigs.configs.haswell_logging_logStdOutCaller = previous;
        }
    }

    private static void testConsoleStreamWriteContract() {
        ByteArrayOutputStream captured = new ByteArrayOutputStream();
        HaswellCoreConsoleStream stream =
                new HaswellCoreConsoleStream(
                        new java.io.PrintStream(captured), "file.encoding", "INFO");
        stream.write(0x10a); // OutputStream.write(int) is defined in terms of the low eight bits.
        check("console stream recognizes newlines in the low byte of write(int)", captured.size() > 0);

        ByteArrayOutputStream slicedOutput = new ByteArrayOutputStream();
        HaswellCoreConsoleStream slicedStream =
                new HaswellCoreConsoleStream(
                        new java.io.PrintStream(slicedOutput), "file.encoding", "INFO");
        slicedStream.write(new byte[] {'\n', 'x', '\n'}, 1, 1);
        check("console stream does not consume bytes outside a valid write slice", slicedOutput.size() == 0);
        slicedStream.write('\n');
        check("console stream flushes the selected slice when its newline is written", slicedOutput.size() > 0);

        boolean badRangeRejected = false;
        try {
            stream.write(new byte[] {1}, -1, 1);
        } catch (IndexOutOfBoundsException expected) {
            badRangeRejected = true;
        }
        check("console stream rejects invalid byte-array ranges", badRangeRejected);

        boolean nullArrayRejected = false;
        try {
            stream.write((byte[]) null, 0, 0);
        } catch (NullPointerException expected) {
            nullArrayRejected = true;
        }
        check("console stream rejects a null byte array even for a zero-length write", nullArrayRejected);
    }

    private static void testPluginTransformRegistrationCanRaceClassLoading() throws Exception {
        boolean nullTransformerRejected = false;
        try {
            HaswellCorePluginTransform.register(null);
        } catch (NullPointerException expected) {
            nullTransformerRejected = true;
        }
        check("plugin transformer registration rejects null before it can break class loading",
                nullTransformerRejected);

        final CountDownLatch transformerEntered = new CountDownLatch(1);
        final CountDownLatch resumeTransform = new CountDownLatch(1);
        final AtomicReference<Throwable> failure = new AtomicReference<Throwable>();
        final byte[] bytecode = new byte[] {1};

        HaswellCorePluginTransform.IPluginClassTransformer blocking =
                (name, transformedName, basicClass, plugin) -> {
                    transformerEntered.countDown();
                    try {
                        if (!resumeTransform.await(5, TimeUnit.SECONDS)) {
                            throw new AssertionError("timed out waiting for the test to resume transformation");
                        }
                    } catch (InterruptedException interrupted) {
                        Thread.currentThread().interrupt();
                        throw new RuntimeException(interrupted);
                    }
                    return basicClass;
                };
        HaswellCorePluginTransform.IPluginClassTransformer removable =
                (name, transformedName, basicClass, plugin) -> basicClass;
        HaswellCorePluginTransform.IPluginClassTransformer trailing =
                (name, transformedName, basicClass, plugin) -> basicClass;
        HaswellCorePluginTransform.register(blocking);
        HaswellCorePluginTransform.register(removable);
        HaswellCorePluginTransform.register(trailing);

        Thread loaderThread = new Thread(() -> {
            try {
                HaswellCorePluginTransform.transform("Probe", "Probe", bytecode, null);
            } catch (Throwable thrown) {
                failure.set(thrown);
            }
        }, "HaswellCore-transform-regression");
        try {
            loaderThread.start();
            boolean entered = transformerEntered.await(5, TimeUnit.SECONDS);
            if (entered) {
                HaswellCorePluginTransform.unregister(removable);
            }
            resumeTransform.countDown();
            loaderThread.join(5000L);
            check("plugin transformers can be removed while a class is being transformed",
                    entered && !loaderThread.isAlive() && failure.get() == null);
        } finally {
            resumeTransform.countDown();
            loaderThread.join(5000L);
            HaswellCorePluginTransform.unregister(blocking);
            HaswellCorePluginTransform.unregister(removable);
            HaswellCorePluginTransform.unregister(trailing);
        }
    }

    private static void testFishingDamageFractionIsStored() {
        WeightedRandomFishable fishable = new WeightedRandomFishable(null, 3);
        WeightedRandomFishable chained = fishable.withDamageFraction(0.625F);
        check("fishing damage fraction setter stores its argument",
                chained == fishable && Float.compare(fishable.getDamageFraction(), 0.625F) == 0);
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private static void testTickCachesSeparateWorlds() throws Exception {
        String mainWorld = "HCCoreMain" + Long.toHexString(System.nanoTime());
        String netherWorld = "HCCoreNether" + Long.toHexString(System.nanoTime());
        String normalizedMainWorld = mainWorld.toLowerCase(Locale.ROOT);
        String normalizedNetherWorld = netherWorld.toLowerCase(Locale.ROOT);
        Class<?> markerClass = String.class;

        net.minecraftforge.cauldron.SushchestvoCache overworldEntityCache =
                new net.minecraftforge.cauldron.SushchestvoCache(
                        null, normalizedMainWorld, "entity", false, false, 1);
        net.minecraftforge.cauldron.SushchestvoCache netherEntityCache =
                new net.minecraftforge.cauldron.SushchestvoCache(
                        null, normalizedNetherWorld, "entity", true, false, 2);
        net.minecraftforge.cauldron.TileEntityCache overworldTileCache =
                new net.minecraftforge.cauldron.TileEntityCache(
                        null, normalizedMainWorld, "tile", false, 1);
        net.minecraftforge.cauldron.TileEntityCache netherTileCache =
                new net.minecraftforge.cauldron.TileEntityCache(
                        null, normalizedNetherWorld, "tile", true, 2);

        Map<String, net.minecraftforge.cauldron.SushchestvoCache> entityWorldCaches =
                new HashMap<String, net.minecraftforge.cauldron.SushchestvoCache>();
        entityWorldCaches.put(normalizedMainWorld, overworldEntityCache);
        entityWorldCaches.put(normalizedNetherWorld, netherEntityCache);
        Map<String, net.minecraftforge.cauldron.TileEntityCache> tileWorldCaches =
                new HashMap<String, net.minecraftforge.cauldron.TileEntityCache>();
        tileWorldCaches.put(normalizedMainWorld, overworldTileCache);
        tileWorldCaches.put(normalizedNetherWorld, netherTileCache);

        Map entityCacheMap = CauldronHooks.sushchestvoCache;
        Map tileCacheMap = CauldronHooks.tileEntityCache;
        Map<String, net.minecraftforge.cauldron.SushchestvoCache> previousEntityCaches =
                (Map<String, net.minecraftforge.cauldron.SushchestvoCache>) entityCacheMap.put(markerClass, entityWorldCaches);
        Map<String, net.minecraftforge.cauldron.TileEntityCache> previousTileCaches =
                (Map<String, net.minecraftforge.cauldron.TileEntityCache>) tileCacheMap.put(markerClass, tileWorldCaches);
        try {
            Map<String, net.minecraftforge.cauldron.SushchestvoCache> currentEntityCaches =
                    (Map<String, net.minecraftforge.cauldron.SushchestvoCache>) entityCacheMap.get(markerClass);
            Map<String, net.minecraftforge.cauldron.TileEntityCache> currentTileCaches =
                    (Map<String, net.minecraftforge.cauldron.TileEntityCache>) tileCacheMap.get(markerClass);
            check("entity tick caches retain independent settings for the same class in different worlds",
                    currentEntityCaches.get(normalizedMainWorld) == overworldEntityCache
                            && currentEntityCaches.get(normalizedNetherWorld) == netherEntityCache);
            check("tile-entity tick caches retain independent settings for the same class in different worlds",
                    currentTileCaches.get(normalizedMainWorld) == overworldTileCache
                            && currentTileCaches.get(normalizedNetherWorld) == netherTileCache);
            Method normalizeWorldName = CauldronHooks.class.getDeclaredMethod("normalizeWorldName", String.class);
            normalizeWorldName.setAccessible(true);
            Locale previousLocale = Locale.getDefault();
            try {
                Locale.setDefault(new Locale("tr", "TR"));
                check("tick cache world-name normalization is independent of the default locale",
                        "iworld".equals(normalizeWorldName.invoke(null, "IWorld")));
            } finally {
                Locale.setDefault(previousLocale);
            }
        } finally {
            if (previousEntityCaches == null) {
                entityCacheMap.remove(markerClass);
            } else {
                entityCacheMap.put(markerClass, previousEntityCaches);
            }
            if (previousTileCaches == null) {
                tileCacheMap.remove(markerClass);
            } else {
                tileCacheMap.put(markerClass, previousTileCaches);
            }
        }
    }

    private static void testBoundingBoxSizeDoesNotOverflow() throws Exception {
        Method volume = CauldronHooks.class.getDeclaredMethod("boundingBoxVolume",
                int.class, int.class, int.class, int.class, int.class, int.class);
        volume.setAccessible(true);
        long ordinaryOverflow = ((Long) volume.invoke(null, 0, 1301, 0, 1301, 0, 1301)).longValue();
        check("large bounding-box volumes do not wrap negative as 32-bit integers",
                ordinaryOverflow == 2202073901L);

        long extremeOverflow = ((Long) volume.invoke(null,
                Integer.MIN_VALUE, Integer.MAX_VALUE,
                Integer.MIN_VALUE, Integer.MAX_VALUE,
                Integer.MIN_VALUE, Integer.MAX_VALUE)).longValue();
        check("extreme bounding-box volumes saturate instead of overflowing 64-bit arithmetic",
                extremeOverflow == Long.MAX_VALUE);
    }

    private static void testWorldMigrationStagesMetadataBeforeMove() throws Exception {
        Method migrate = CauldronUtils.class.getDeclaredMethod("moveWorldWithLevelDat",
                File.class, File.class, File.class);
        migrate.setAccessible(true);
        File temporaryRoot = Files.createTempDirectory("haswell-world-migration-").toFile();
        try {
            File oldContainer = new File(temporaryRoot, "legacy");
            File newContainer = new File(temporaryRoot, "current");
            File oldWorld = new File(oldContainer, "DIM-1");
            File newWorld = new File(newContainer, "DIM-1");
            File region = new File(oldWorld, "region/r.0.0.mca");
            oldWorld.mkdirs();
            newContainer.mkdirs();
            new File(region.getParent()).mkdirs();

            byte[] sourceMetadata = "overworld metadata".getBytes(StandardCharsets.UTF_8);
            byte[] previousWorldMetadata = "old dimension metadata".getBytes(StandardCharsets.UTF_8);
            byte[] regionData = new byte[] { 1, 3, 5, 7 };
            Files.write(new File(oldContainer, "level.dat").toPath(), sourceMetadata);
            Files.write(new File(oldWorld, "level.dat").toPath(), previousWorldMetadata);
            Files.write(region.toPath(), regionData);

            migrate.invoke(null, oldWorld, newWorld, new File(oldContainer, "level.dat"));
            File[] migratedFiles = newWorld.listFiles();
            boolean leftoverTransactionFile = false;
            if (migratedFiles != null) {
                for (File file : migratedFiles) {
                    if (file.getName().startsWith(".haswellcore-level-dat-")) {
                        leftoverTransactionFile = true;
                    }
                }
            }
            check("world migration installs level.dat before moving and preserves region data",
                    !oldWorld.exists()
                            && java.util.Arrays.equals(sourceMetadata,
                                    Files.readAllBytes(new File(newWorld, "level.dat").toPath()))
                            && java.util.Arrays.equals(regionData,
                                    Files.readAllBytes(new File(newWorld, "region/r.0.0.mca").toPath())));
            check("successful world migration cleans up its staged metadata and backup",
                    !leftoverTransactionFile);

            File missingContainer = new File(temporaryRoot, "legacy-missing-level");
            File missingWorld = new File(missingContainer, "DIM-1");
            File missingDestination = new File(new File(temporaryRoot, "current-missing-level"), "DIM-1");
            File missingRegion = new File(missingWorld, "region/r.0.0.mca");
            missingWorld.mkdirs();
            new File(missingRegion.getParent()).mkdirs();
            Files.write(missingRegion.toPath(), regionData);
            Throwable missingMetadataFailure = null;
            try {
                migrate.invoke(null, missingWorld, missingDestination,
                        new File(missingContainer, "level.dat"));
            } catch (InvocationTargetException expectedFailure) {
                missingMetadataFailure = expectedFailure.getCause();
            }
            check("missing migration metadata fails before moving or altering the old world",
                    missingMetadataFailure instanceof IOException
                            && missingWorld.isDirectory()
                            && !missingDestination.exists()
                            && java.util.Arrays.equals(regionData, Files.readAllBytes(missingRegion.toPath())));
        } finally {
            deleteRecursively(temporaryRoot);
        }
    }

    private static void testOreDefinitionsAreDefensiveCopies() throws Exception {
        InputStream input = OreDictionaryInterface.class.getResourceAsStream("OreDictionaryInterface.class");
        if (input == null) {
            throw new IllegalStateException("Could not load OreDictionaryInterface bytecode for the regression check");
        }
        ClassReader reader;
        try {
            reader = new ClassReader(input);
        } finally {
            input.close();
        }

        final boolean[] usesBukkitCopy = new boolean[1];
        final boolean[] usesCraftMirror = new boolean[1];
        reader.accept(new ClassVisitor(Opcodes.ASM5) {
            @Override
            public MethodVisitor visitMethod(int access, String name, String descriptor,
                                             String signature, String[] exceptions) {
                if (!"getDefinitions".equals(name)) {
                    return null;
                }
                return new MethodVisitor(Opcodes.ASM5) {
                    @Override
                    public void visitMethodInsn(int opcode, String owner, String methodName,
                                                String methodDescriptor, boolean isInterface) {
                        if (!"org/bukkit/craftbukkit/v1_7_R4/inventory/CraftItemStack".equals(owner)) {
                            return;
                        }
                        if ("asBukkitCopy".equals(methodName)) {
                            usesBukkitCopy[0] = true;
                        } else if ("asCraftMirror".equals(methodName)) {
                            usesCraftMirror[0] = true;
                        }
                    }
                };
            }
        }, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);

        check("OreDictionary definitions use defensive Bukkit copies, not inventory mirrors",
                usesBukkitCopy[0] && !usesCraftMirror[0]);
    }

    private static void testJulMessageFormatting() {
        java.util.logging.LogRecord parameterized = new java.util.logging.LogRecord(
                java.util.logging.Level.INFO, "Plugin {0} loaded in {1}ms");
        parameterized.setParameters(new Object[] { "Example", 42 });
        checkEquals("JUL MessageFormat parameters are substituted", "Plugin Example loaded in 42ms",
                JulLogManager.formatJulMessage(parameterized));

        java.util.logging.LogRecord bundleMessage = new java.util.logging.LogRecord(
                java.util.logging.Level.INFO, "greeting");
        bundleMessage.setResourceBundle(new java.util.ListResourceBundle() {
            @Override
            protected Object[][] getContents() {
                return new Object[][] { { "greeting", "Hello {0}" } };
            }
        });
        bundleMessage.setParameters(new Object[] { "world" });
        checkEquals("JUL resource bundles are applied before parameter formatting", "Hello world",
                JulLogManager.formatJulMessage(bundleMessage));

        java.util.logging.LogRecord malformedPattern = new java.util.logging.LogRecord(
                java.util.logging.Level.INFO, "Malformed {0");
        malformedPattern.setParameters(new Object[] { "pattern" });
        checkEquals("Malformed JUL patterns preserve their original text", "Malformed {0",
                JulLogManager.formatJulMessage(malformedPattern));

        CapturingJulLogger logger = new CapturingJulLogger();
        String bundleName = JulMessageTestBundle.class.getName();
        logger.logrb(java.util.logging.Level.INFO, "Regression", "testJulMessageFormatting",
                bundleName, "greeting");
        checkEquals("JUL logrb resolves its resource bundle", "Hello {0}",
                JulLogManager.formatJulMessage(logger.lastRecord));

        logger.logrb(java.util.logging.Level.INFO, "Regression", "testJulMessageFormatting",
                bundleName, "greeting", new Object[] { "world" });
        checkEquals("JUL logrb formats resource-bundle parameters", "Hello world",
                JulLogManager.formatJulMessage(logger.lastRecord));

        Throwable logged = new IllegalStateException("logrb throwable");
        logger.logrb(java.util.logging.Level.INFO, "Regression", "testJulMessageFormatting",
                bundleName, "farewell", logged);
        check("JUL logrb preserves its throwable", logger.lastRecord != null
                && logger.lastRecord.getThrown() == logged
                && "Goodbye".equals(JulLogManager.formatJulMessage(logger.lastRecord)));

        final int[] suppressedParameterConversions = new int[1];
        Object countedParameter = new Object() {
            @Override
            public String toString() {
                suppressedParameterConversions[0]++;
                return "should not be formatted";
            }
        };
        logger.loggable = false;
        logger.log(java.util.logging.Level.INFO, "Suppressed {0}", countedParameter);
        logger.log(java.util.logging.Level.INFO, "Suppressed {0}", new Object[] { countedParameter });
        logger.loggable = true;
        check("disabled JUL log calls do not format parameters eagerly",
                suppressedParameterConversions[0] == 0);
    }

    private static final class CapturingJulLogger extends JulLogManager.JulToLog4jLogger {
        private java.util.logging.LogRecord lastRecord;
        private boolean loggable = true;

        private CapturingJulLogger() {
            super("io.github.haswellcore.regression.jul");
        }

        @Override
        public boolean isLoggable(java.util.logging.Level level) {
            return loggable;
        }

        @Override
        public void log(java.util.logging.LogRecord record) {
            this.lastRecord = record;
        }
    }

    public static final class JulMessageTestBundle extends java.util.ListResourceBundle {
        @Override
        protected Object[][] getContents() {
            return new Object[][] {
                    { "greeting", "Hello {0}" },
                    { "farewell", "Goodbye" }
            };
        }
    }

    private static void testPlayerInventoryArmorContentsReplacement() {
        boolean initialArmorContentsStored = false;
        boolean bootsReplaced = false;
        boolean omittedArmorCleared = false;
        boolean individualArmorSettersWork = false;
        boolean nullArrayClearsAllSlots = false;
        boolean armorFixturesAvailable = false;
        try {
            // Build mirrors directly from vanilla Items fields. The standalone self-test runs
            // before FML's Loader initializes ID registries, so asNMSCopy(Bukkit ItemStack)
            // cannot resolve raw Bukkit material IDs here.
            Class<?> items = Class.forName("net.minecraft.init.Items", true,
                    InventoryPlayer.class.getClassLoader());
            ItemStack leatherBoots = nmsArmorItem(items, "leather_boots");
            ItemStack chainmailLeggings = nmsArmorItem(items, "chainmail_leggings");
            ItemStack ironChestplate = nmsArmorItem(items, "iron_chestplate");
            ItemStack goldenHelmet = nmsArmorItem(items, "golden_helmet");
            ItemStack diamondBoots = nmsArmorItem(items, "diamond_boots");
            armorFixturesAvailable = sameArmorItem(leatherBoots, leatherBoots)
                    && sameArmorItem(chainmailLeggings, chainmailLeggings)
                    && sameArmorItem(ironChestplate, ironChestplate)
                    && sameArmorItem(goldenHelmet, goldenHelmet)
                    && sameArmorItem(diamondBoots, diamondBoots);

            CraftInventoryPlayer inventory = new CraftInventoryPlayer(new InventoryPlayer(null));
            inventory.setArmorContents(new ItemStack[]{
                    leatherBoots, chainmailLeggings, ironChestplate, goldenHelmet
            });
            ItemStack[] initialArmor = inventory.getArmorContents();
            initialArmorContentsStored = initialArmor.length == 4
                    && sameArmorItem(initialArmor[0], leatherBoots)
                    && sameArmorItem(initialArmor[1], chainmailLeggings)
                    && sameArmorItem(initialArmor[2], ironChestplate)
                    && sameArmorItem(initialArmor[3], goldenHelmet);

            inventory.setArmorContents(new ItemStack[]{diamondBoots});
            bootsReplaced = sameArmorItem(inventory.getBoots(), diamondBoots);
            omittedArmorCleared = inventory.getLeggings() == null
                    && inventory.getChestplate() == null
                    && inventory.getHelmet() == null;

            inventory.setBoots(diamondBoots);
            inventory.setLeggings(chainmailLeggings);
            inventory.setChestplate(ironChestplate);
            inventory.setHelmet(goldenHelmet);
            individualArmorSettersWork = sameArmorItem(inventory.getBoots(), diamondBoots)
                    && sameArmorItem(inventory.getLeggings(), chainmailLeggings)
                    && sameArmorItem(inventory.getChestplate(), ironChestplate)
                    && sameArmorItem(inventory.getHelmet(), goldenHelmet);

            inventory.setArmorContents(null);
            nullArrayClearsAllSlots = inventory.getBoots() == null
                    && inventory.getLeggings() == null
                    && inventory.getChestplate() == null
                    && inventory.getHelmet() == null;
        } catch (Throwable failure) {
            failure.printStackTrace(System.err);
        }

        check("PlayerInventory armor regression setup creates vanilla ItemStack fixtures",
                armorFixturesAvailable);
        check("PlayerInventory setArmorContents stores all four armor slots in Bukkit order",
                initialArmorContentsStored);
        check("PlayerInventory setArmorContents replaces the provided boots slot", bootsReplaced);
        check("PlayerInventory setArmorContents clears armor omitted from a partial array", omittedArmorCleared);
        check("PlayerInventory individual armor setters update their dedicated slots", individualArmorSettersWork);
        check("PlayerInventory setArmorContents clears every armor slot for a null array",
                nullArrayClearsAllSlots);
    }

    private static ItemStack nmsArmorItem(Class<?> items, String fieldName) throws Exception {
        net.minecraft.item.Item item = (net.minecraft.item.Item) items.getField(fieldName).get(null);
        return org.bukkit.craftbukkit.v1_7_R4.inventory.CraftItemStack.asCraftMirror(
                new net.minecraft.item.ItemStack(item, 1, 0));
    }

    private static boolean sameArmorItem(ItemStack actual, ItemStack expected) {
        if (actual == null || expected == null) return false;
        net.minecraft.item.ItemStack actualNms =
                org.bukkit.craftbukkit.v1_7_R4.inventory.CraftItemStack.asNMSCopy(actual);
        net.minecraft.item.ItemStack expectedNms =
                org.bukkit.craftbukkit.v1_7_R4.inventory.CraftItemStack.asNMSCopy(expected);
        return actualNms != null && expectedNms != null && actualNms.getItem() == expectedNms.getItem();
    }

    private static void testManuallyAbandonedConversationCanceller() {
        boolean contractWorks = false;
        try {
            ManuallyAbandonedConversationCanceller canceller = new ManuallyAbandonedConversationCanceller();
            canceller.setConversation(null);
            ConversationCanceller copy = canceller.clone();
            contractWorks = !canceller.cancelBasedOnInput(null, null)
                    && copy instanceof ManuallyAbandonedConversationCanceller
                    && copy != canceller
                    && !copy.cancelBasedOnInput(null, null);
        } catch (Throwable failure) {
            failure.printStackTrace(System.err);
        }
        check("Manual conversation canceller is a non-cancelling marker and can be cloned", contractWorks);
    }

    private static void testConfigCommandPreservesSettingTypes() throws Exception {
        File file = File.createTempFile("hccore-config-test", ".yml");
        try {
            ProbeConfig config = new ProbeConfig(file);
            check("ConfigBase uses the requested default for a missing integer path",
                    config.getInt("settings.missing-interval", 17) == 17);
            config.set("settings.tick-interval", Integer.valueOf(4));
            config.set("settings.enabled", Boolean.TRUE);
            config.set("settings.label", "keep-this-string");

            Setting interval = config.getOrCreateSetting("settings.tick-interval");
            check("dynamic integer config path becomes an IntSetting",
                    interval instanceof IntSetting && Integer.valueOf(4).equals(interval.getValue()));
            interval.setValue("9");
            check("setting an integer config path preserves and updates its numeric value",
                    config.getInt("settings.tick-interval", 0) == 9);

            Setting enabled = config.getOrCreateSetting("settings.enabled");
            check("dynamic boolean config path remains a BoolSetting",
                    enabled != null && Boolean.TRUE.equals(enabled.getValue()));
            check("non-scalar config paths are not silently coerced into booleans",
                    config.getOrCreateSetting("settings.label") == null
                            && "keep-this-string".equals(config.getString("settings.label", null)));
        } finally {
            file.delete();
        }
    }

    private static void testCommandTabCompletionStopsAfterValue() {
        final CommandSender sender = (CommandSender) Proxy.newProxyInstance(
                CommandSender.class.getClassLoader(), new Class<?>[]{CommandSender.class},
                new InvocationHandler() {
                    @Override
                    public Object invoke(Object proxy, Method method, Object[] args) {
                        return defaultProxyValue(method.getReturnType());
                    }
                });
        try {
            String[] settingAndValue = new String[]{"set", "settings.test", "7"};
            List<String> cauldron = new CauldronCommand().tabComplete(sender, "cauldron", settingAndValue);
            List<String> tileEntities = new TileEntityCommand().tabComplete(sender, "cauldron_te", settingAndValue);
            List<String> entities = new SushchestvoCommand().tabComplete(sender, "cauldron_e", settingAndValue);
            check("Cauldron commands stop suggesting setting names after the value argument",
                    cauldron.isEmpty() && tileEntities.isEmpty() && entities.isEmpty());
        } catch (Throwable failure) {
            check("Cauldron commands stop suggesting setting names after the value argument", false);
            failure.printStackTrace(System.err);
        }
    }

    private static <T> T recordingProxy(final Class<T> type, final Map<String, Integer> calls,
                                        final String prefix) {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type},
                new InvocationHandler() {
                    @Override
                    public Object invoke(Object proxy, Method method, Object[] args) {
                        String name = method.getName();
                        if ("toString".equals(name)) return "LifecycleProbe[" + type.getSimpleName() + "]";
                        if ("hashCode".equals(name)) return Integer.valueOf(System.identityHashCode(proxy));
                        if ("equals".equals(name)) return Boolean.valueOf(proxy == args[0]);
                        increment(calls, prefix + name);
                        if ("callEvent".equals(name) && args != null && args.length == 1 && args[0] != null) {
                            increment(calls, "event:" + args[0].getClass().getSimpleName());
                        }
                        return defaultProxyValue(method.getReturnType());
                    }
                }));
    }

    private static Object defaultProxyValue(Class<?> type) {
        if (!type.isPrimitive()) {
            return null;
        }
        if (type == Boolean.TYPE) return Boolean.FALSE;
        if (type == Integer.TYPE) return Integer.valueOf(0);
        if (type == Long.TYPE) return Long.valueOf(0L);
        if (type == Double.TYPE) return Double.valueOf(0.0D);
        if (type == Float.TYPE) return Float.valueOf(0.0F);
        if (type == Short.TYPE) return Short.valueOf((short) 0);
        if (type == Byte.TYPE) return Byte.valueOf((byte) 0);
        if (type == Character.TYPE) return Character.valueOf((char) 0);
        return null;
    }

    private static int count(Map<String, Integer> counts, String name) {
        Integer value = counts.get(name);
        return value == null ? 0 : value.intValue();
    }

    private static void increment(Map<String, Integer> counts, String name) {
        Integer value = counts.get(name);
        counts.put(name, Integer.valueOf(value == null ? 1 : value.intValue() + 1));
    }

    private static void deleteRecursively(File file) {
        if (file == null || !file.exists()) {
            return;
        }
        File[] children = file.listFiles();
        if (children != null) {
            for (File child : children) {
                deleteRecursively(child);
            }
        }
        file.delete();
    }

    private static final class SaveResourceProbePlugin extends HaswellCoreModPlugin {
        private final InputStream resource;

        SaveResourceProbePlugin(String name, InputStream resource) {
            super(name, "1.0");
            this.resource = resource;
        }

        @Override
        public InputStream getResource(String filename) {
            return resource;
        }
    }

    private static final class LifecycleProbePlugin extends HaswellCoreModPlugin {
        int disableCalls;

        LifecycleProbePlugin(String name) {
            super(name, "1.0");
        }

        @Override
        public void onDisable() {
            disableCalls++;
        }
    }

    private static final class ProbeConfig extends ConfigBase {
        ProbeConfig(File file) {
            super(file.getAbsolutePath(), "probe");
        }

        @Override
        protected void addCommands() {
        }

        @Override
        protected void load() {
        }
    }

    private static final class ChildFirstNeiFixtureClassLoader extends java.net.URLClassLoader {
        ChildFirstNeiFixtureClassLoader(java.net.URL classesRoot, ClassLoader parent) {
            super(new java.net.URL[]{classesRoot}, parent);
        }

        @Override
        protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
            if (!name.startsWith("codechicken.nei.")
                    && !name.startsWith("net.minecraft.entity.player.")) {
                return super.loadClass(name, resolve);
            }
            synchronized (getClassLoadingLock(name)) {
                Class<?> loaded = findLoadedClass(name);
                if (loaded == null) {
                    try {
                        loaded = findClass(name);
                    } catch (ClassNotFoundException notInFixture) {
                        loaded = super.loadClass(name, false);
                    }
                }
                if (resolve) {
                    resolveClass(loaded);
                }
                return loaded;
            }
        }
    }

    private static final class ChildFirstWorldGuardClassLoader extends java.net.URLClassLoader {
        ChildFirstWorldGuardClassLoader(java.net.URL classesRoot, ClassLoader parent) {
            super(new java.net.URL[]{classesRoot}, parent);
        }

        @Override
        protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
            if (!name.startsWith("com.sk89q.worldguard.")) {
                return super.loadClass(name, resolve);
            }
            synchronized (getClassLoadingLock(name)) {
                Class<?> loaded = findLoadedClass(name);
                if (loaded == null) {
                    try {
                        loaded = findClass(name);
                    } catch (ClassNotFoundException notInFixture) {
                        loaded = super.loadClass(name, false);
                    }
                }
                if (resolve) {
                    resolveClass(loaded);
                }
                return loaded;
            }
        }
    }

    private static Plugin fakePlugin(final String name) {
        return fakePlugin(name, Plugin.class.getClassLoader());
    }

    private static Plugin fakePlugin(final String name, ClassLoader classLoader) {
        return (Plugin) Proxy.newProxyInstance(classLoader, new Class<?>[]{Plugin.class},
                new InvocationHandler() {
                    @Override
                    public Object invoke(Object proxy, Method method, Object[] args) {
                        String methodName = method.getName();
                        if ("getName".equals(methodName)) return name;
                        if ("isEnabled".equals(methodName)) return Boolean.TRUE;
                        if ("toString".equals(methodName)) return name;
                        if ("hashCode".equals(methodName)) return System.identityHashCode(proxy);
                        if ("equals".equals(methodName)) return proxy == args[0];
                        Class<?> type = method.getReturnType();
                        if (type == Boolean.TYPE) return Boolean.FALSE;
                        if (type == Integer.TYPE) return Integer.valueOf(0);
                        if (type == Long.TYPE) return Long.valueOf(0L);
                        if (type == Double.TYPE) return Double.valueOf(0.0D);
                        if (type == Float.TYPE) return Float.valueOf(0.0F);
                        if (type == Short.TYPE) return Short.valueOf((short) 0);
                        if (type == Byte.TYPE) return Byte.valueOf((byte) 0);
                        if (type == Character.TYPE) return Character.valueOf((char) 0);
                        return null;
                    }
                });
    }

    private static Object getStaticField(String name) throws Exception {
        java.lang.reflect.Field field = HaswellCoreProtection.class.getDeclaredField(name);
        field.setAccessible(true);
        return field.get(null);
    }

    private static void setStaticField(String name, Object value) throws Exception {
        java.lang.reflect.Field field = HaswellCoreProtection.class.getDeclaredField(name);
        field.setAccessible(true);
        field.set(null, value);
    }

    private static boolean invokeBoolean(String name, Class<?>[] parameterTypes, Object... args) throws Exception {
        Method method = HaswellCoreProtection.class.getDeclaredMethod(name, parameterTypes);
        method.setAccessible(true);
        return Boolean.TRUE.equals(method.invoke(null, args));
    }

    private static Object invokeBridge(InvocationHandler bridge, Method method, Object[] args) throws Exception {
        try {
            return bridge.invoke(null, method, args);
        } catch (Throwable failure) {
            if (failure instanceof Exception) {
                throw (Exception) failure;
            }
            if (failure instanceof Error) {
                throw (Error) failure;
            }
            throw new AssertionError(failure);
        }
    }

    private static void check(String message, boolean passed) {
        if (passed) {
            System.out.println("PASS " + message);
        } else {
            failures++;
            failedChecks.add(message);
            System.err.println("FAIL " + message);
        }
    }

    private static void checkEquals(String message, Object expected, Object actual) {
        check(message, expected == null ? actual == null : expected.equals(actual));
    }

    public interface OverloadedRequest {
        String request(String value);
    }

    public interface CrossLoaderRequest {
        String request(LoaderFixPayload value);
    }

    public interface GenericRequest<T> {
        T value();
    }

    public static final class CovariantRequestTarget implements GenericRequest<String> {
        @Override
        public String value() {
            return "covariant-result";
        }
    }

    public static final class LoaderFixPayload {
        public String value;
    }

    private static final class TrackingInputStream extends java.io.ByteArrayInputStream {
        boolean closed;

        TrackingInputStream(byte[] contents) {
            super(contents);
        }

        @Override
        public void close() throws java.io.IOException {
            closed = true;
            super.close();
        }
    }

    private static final class FailingInputStream extends InputStream {
        boolean emittedByte;
        boolean closed;

        @Override
        public int read() throws IOException {
            if (!emittedByte) {
                emittedByte = true;
                return 1;
            }
            throw new IOException("intentional self-test read failure");
        }

        @Override
        public void close() {
            closed = true;
        }
    }

    public static final class CrossLoaderRequestTarget {
        public String request(Integer value) {
            return "integer:" + value;
        }

        public String request(LoaderFixPayload value) {
            return "payload:" + value.value;
        }
    }

    public static final class OverloadedRequestTarget {
        public String request(Integer value) {
            return "integer:" + value;
        }

        public String request(String value) {
            return "string:" + value;
        }
    }

    private static final class EqualValue {
        private final String value;

        private EqualValue(String value) {
            this.value = value;
        }

        @Override
        public boolean equals(Object other) {
            return other instanceof EqualValue && value.equals(((EqualValue) other).value);
        }

        @Override
        public int hashCode() {
            return value.hashCode();
        }
    }

    public static final class CountingListener implements Listener {
        int breakCalls;
        int delegateCalls;

        @EventHandler
        public void onBreak(BreakBlockEvent event) {
            breakCalls++;
        }

        @EventHandler
        public void onDelegate(DelegateEvent event) {
            delegateCalls++;
        }
    }
}
