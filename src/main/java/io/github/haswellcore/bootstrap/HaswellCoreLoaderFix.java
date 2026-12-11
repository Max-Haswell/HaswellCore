package io.github.haswellcore.bootstrap;

import io.github.haswellcore.HaswellCoreConfigs;
import net.minecraft.launchwrapper.Launch;
import net.minecraft.launchwrapper.LaunchClassLoader;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * HaswellCore - LoaderFix, absorbed into the core (both parts).
 *
 * <p>Under GravitLauncher's ServerWrapper the session-check pipeline
 * ({@code pro.gravit.launcher.*}) and its websocket service live inside ServerWrapper itself,
 * on the system classpath, while the server's authlib - repacked into the server jars by
 * {@code installAuthlib} - references them from the LaunchWrapper child classloader. Left
 * alone, the child resolves its own shaded copies whose static service holder is never
 * initialised, and session verification fails with "Failed to verify username!".</p>
 *
 * <p>The community mini-mod LoaderFix fixed this with a coremod that (1) delegated
 * {@code pro.gravit.*} and {@code org.apache.logging.log4j.*} to the parent classloader and
 * (2) installed a {@link Bridge} proxy into the child copy of the launcher's {@code Request}
 * class, forwarding every call to the wrapper's live service while converting arguments and
 * results across the two classloaders. Both parts live here now: the exclusions are registered
 * from {@link HaswellCoremodHook}, which CoreModManager already calls with the live
 * {@link LaunchClassLoader}, and the proxy is installed from a daemon thread a couple of
 * seconds later - the same rhythm as the original coremod (exclusions at class-init, sync
 * 2s after {@code injectData}). No separate coremod jar is needed, and its "Missing
 * @MCVersion" warning disappears together with the jar.</p>
 *
 * <p>Everything here is defensive: the glue stays completely silent unless a Gravit marker is
 * visible in some classloader; exclusions are registered only when the wrapper side is present
 * (an exclusion without a resolvable parent-side class would turn a loadable class into a
 * {@code ClassNotFoundException}); the sync only acts when the loaders really hold different
 * {@code Request} classes; and any failure is logged and skipped - boot must never die because
 * of glue. Every decision prints a one-line diagnostic so a server log pins the whole topology.</p>
 */
public final class HaswellCoreLoaderFix {

    private HaswellCoreLoaderFix() {
        // Seal
    }

    /** Marker classes whose presence in a classloader proves a Gravit installation is around. */
    private static final String[] SERVERWRAPPER_MARKERS = {
        "pro/gravit/launcher/server/ServerWrapper.class",
        "pro/gravit/launcher/request/Request.class",
        "pro/gravit/launcher/base/request/Request.class",
    };

    /** Known layouts of the launcher's static request holder, oldest first. */
    private static final String[] REQUEST_CLASSES = {
        "pro.gravit.launcher.request.Request",
        "pro.gravit.launcher.base.request.Request",
    };

    /** {@code sun.misc.Unsafe.theUnsafe}, used to allocate instances without a constructor. */
    private static Object unsafe;
    private static Method allocMethod;

    /**
     * Per-call bridge trace (invoke / arguments / forwarding / return lines), controlled by
     * {@code haswell.loaderfix.verbose}. Off by default: the bridge fires on every player
     * join, and a success trace on every login is noise rather than diagnostics. Failures
     * and the once-per-launch startup lines are logged regardless.
     */
    private static boolean verbose = false;

    /**
     * Conversion-issue lines (skipped fields, depth limit, conv failures) are capped: a
     * single broken field would otherwise repeat in the log on every player join. The
     * first few are printed, then silence - hard failures inside invoke stay unconditional.
     */
    private static final int MAX_CONV_ISSUE_LINES = 5;
    private static int convIssueLines = 0;

    /** Prints one conversion-issue line while the cap has not been reached. */
    private static void convIssue(String line) {
        if (verbose || convIssueLines < MAX_CONV_ISSUE_LINES) {
            convIssueLines++;
            System.out.println("[HaswellCore] LoaderFix: " + line);
        }
    }

    static {
        try {
            Class<?> unsafeClass = Class.forName("sun.misc.Unsafe");
            Field theUnsafe = unsafeClass.getDeclaredField("theUnsafe");
            theUnsafe.setAccessible(true);
            unsafe = theUnsafe.get(null);
            allocMethod = unsafeClass.getMethod("allocateInstance", Class.class);
        } catch (Throwable unavailable) {
            System.out.println("[HaswellCore] LoaderFix: unsafe unavailable: " + unavailable);
        }
    }

    /**
     * Register the LoaderFix classloader exclusions and schedule the request-service bridge.
     * No-op (and never throws) when disabled by config, when the parent does not look like a
     * ServerWrapper environment, or when anything else goes wrong.
     *
     * @param classLoader the live LaunchWrapper classloader, as handed to CoreModManager
     */
    public static void install(LaunchClassLoader classLoader) {
        try {
            if (!HaswellCoreConfigs.configs.haswell_loaderfix_enabled) {
                return;
            }
            verbose = HaswellCoreConfigs.configs.haswell_loaderfix_verbose;
            // The gate looks at the system classloader, not at classLoader.getParent(): under
            // ServerWrapper the wrapper jars live on the system classpath, while the game
            // loader's parent has differed between launch topologies (in-process launch vs
            // spawned JVM), and a parent-only gate went silently dead on some of them.
            ClassLoader sys = ClassLoader.getSystemClassLoader();
            ClassLoader parent = classLoader.getParent();
            boolean systemMarked = hasGravitMarker(sys);
            boolean parentMarked = hasGravitMarker(parent);
            boolean gameMarked = hasGravitMarker(classLoader);
            boolean wrapperSide = systemMarked || parentMarked;
            if (!wrapperSide && !gameMarked) {
                return; // no Gravit installation around - keep the vanilla behaviour, stay quiet
            }
            if (wrapperSide) {
                // The same exclusions the original LoaderFix coremod registered: without them
                // the game loader resolves its own shaded copies of the launcher pipeline,
                // whose static service holder is never initialised. log4j2 is safe here because
                // the core bootstrap itself needs log4j2 from the system classpath before this
                // code ever runs, so the parent always carries it in a working setup.
                classLoader.addClassLoaderExclusion("pro.gravit.");
                classLoader.addClassLoaderExclusion("org.apache.logging.log4j.");
            }
            System.out.println("[HaswellCore] LoaderFix: active; gravit markers - system=" + systemMarked
                + ", parent=" + parentMarked + ", game=" + gameMarked + "; exclusions=" + wrapperSide
                + "; loaders: " + describeLoaders(classLoader));
            // Same rhythm as the original coremod: injectData started a daemon thread that
            // synced the request service two seconds later, once ServerWrapper had initialised it.
            Thread sync = new Thread(new Runnable() {
                @Override
                public void run() {
                    try {
                        Thread.sleep(2000L);
                        syncRequestService();
                    } catch (Throwable delayedFailed) {
                        System.out.println("[HaswellCore] LoaderFix: delayed sync failed: " + delayedFailed);
                    }
                }
            }, "HaswellCore-LoaderFixSync");
            sync.setDaemon(true);
            sync.start();
        } catch (Throwable glueFailed) {
            System.out.println("[HaswellCore] LoaderFix: glue skipped: " + glueFailed);
        }
    }

    /**
     * Copies the wrapper's live request service into the game classloader's copy of the
     * launcher's static {@code Request} holder, through a {@link Bridge} proxy that converts
     * arguments and results between the two classloaders. Mirrors LoaderFix.syncRequestService.
     */
    private static void syncRequestService() {
        try {
            ClassLoader sys = ClassLoader.getSystemClassLoader();
            ClassLoader game = Launch.classLoader;
            Class<?> sysRequest = null;
            Class<?> gameRequest = null;
            for (String candidate : REQUEST_CLASSES) {
                Class<?> inSys = quietlyLoad(sys, candidate);
                Class<?> inGame = quietlyLoad(game, candidate);
                System.out.println("[HaswellCore] LoaderFix: candidate " + candidate + ": system="
                    + srcOf(inSys, sys) + ", game=" + srcOf(inGame, game) + ", same=" + (inSys == inGame));
                if (sysRequest == null && inSys != null && inGame != null && inSys != inGame) {
                    sysRequest = inSys;
                    gameRequest = inGame;
                }
            }
            if (sysRequest == null) {
                System.out.println("[HaswellCore] LoaderFix: no Request class pair differs between the loaders"
                    + " - nothing to do");
                return;
            }
            Field sysField = sysRequest.getDeclaredField("requestService");
            sysField.setAccessible(true);
            Object service = sysField.get(null);
            if (service == null) {
                Thread.sleep(1000L);
                service = sysField.get(null);
            }
            if (service == null) {
                System.out.println("[HaswellCore] LoaderFix: wrapper service still null");
                return;
            }
            System.out.println("[HaswellCore] LoaderFix: wrapper service impl: " + service.getClass().getName());
            for (Method method : service.getClass().getMethods()) {
                if (method.getName().startsWith("request")) {
                    System.out.println("[HaswellCore] LoaderFix:   has " + method.getName()
                        + "/" + method.getParameterTypes().length);
                }
            }
            Field gameField = gameRequest.getDeclaredField("requestService");
            gameField.setAccessible(true);
            Object proxy = Proxy.newProxyInstance(Launch.classLoader, new Class[]{gameField.getType()},
                new Bridge(service, sys, Launch.classLoader));
            gameField.set(null, proxy);
            System.out.println("[HaswellCore] LoaderFix: proxy installed");
        } catch (Throwable syncFailed) {
            System.out.println("[HaswellCore] LoaderFix: sync failed: " + syncFailed);
            dump(syncFailed);
        }
    }

    /**
     * Maximum length of an echoed exception message. A malformed value can carry a
     * megabyte-sized message (e.g. a number parser choking on an ANSI-coloured dump),
     * and one console line must never become that big - the downstream ANSI parser
     * (jansi, wrapped by ServerWrapper) fails on it.
     */
    private static final int MAX_ECHO = 500;

    /**
     * One-line form of a Throwable with the message clipped to {@link #MAX_ECHO} characters.
     * Exception messages are not bounded in size, and an unclipped one would flood the
     * console and break the ANSI parser downstream.
     */
    private static String clip(Throwable thrown) {
        String message = String.valueOf(thrown.getMessage());
        if (message.length() > MAX_ECHO) {
            message = message.substring(0, MAX_ECHO) + "... (" + message.length() + " chars)";
        }
        return thrown.getClass().getName() + ": " + message;
    }

    /**
     * Prints a throwable and up to twelve causes, the way the original LoaderFix did -
     * but with clipped messages and bounded stack traces, so one broken value cannot
     * flood the console with megabyte-sized lines.
     */
    private static void dump(Throwable thrown) {
        for (int i = 0; thrown != null && i < 12; i++) {
            System.out.println("[HaswellCore] LoaderFix: cause[" + i + "]: " + clip(thrown));
            StackTraceElement[] trace = thrown.getStackTrace();
            int shown = Math.min(trace.length, 30);
            for (int j = 0; j < shown; j++) {
                System.out.println("\tat " + trace[j]);
            }
            if (trace.length > shown) {
                System.out.println("\t... " + (trace.length - shown) + " more");
            }
            thrown = thrown.getCause();
        }
    }

    private static boolean hasGravitMarker(ClassLoader loader) {
        if (loader == null) {
            return false;
        }
        for (String marker : SERVERWRAPPER_MARKERS) {
            try {
                if (loader.getResource(marker) != null) {
                    return true;
                }
            } catch (Throwable lookupFailed) {
                // a broken loader must not take the glue down with it
            }
        }
        return false;
    }

    /** Names of the classloader chain, for the one-line boot diagnostic. */
    private static String describeLoaders(ClassLoader loader) {
        StringBuilder chain = new StringBuilder();
        for (int depth = 0; loader != null && depth < 5; depth++) {
            if (chain.length() > 0) {
                chain.append(" -> ");
            }
            chain.append(loader.getClass().getName());
            loader = loader.getParent();
        }
        return chain.toString();
    }

    private static Class<?> quietlyLoad(ClassLoader loader, String name) {
        if (loader == null) {
            return null;
        }
        try {
            return loader.loadClass(name);
        } catch (Throwable absent) {
            return null;
        }
    }

    /** Where a class actually comes from: its name plus the jar URL the loader resolves it to. */
    private static String srcOf(Class<?> type, ClassLoader loader) {
        if (type == null) {
            return "absent";
        }
        String url = "?";
        try {
            if (loader != null) {
                java.net.URL resolved = loader.getResource(type.getName().replace('.', '/') + ".class");
                if (resolved != null) {
                    url = resolved.toString();
                }
            }
        } catch (Throwable lookupFailed) {
            // diagnostics only
        }
        return type.getName() + " @" + url;
    }

    /**
     * Cross-classloader bridge: implements the game-side request-service interface and forwards
     * every call to the wrapper's live service object, converting arguments (game -> sys) and
     * the result (sys -> game) field by field. Mirrors LoaderFixCore$Bridge.
     */
    static final class Bridge implements InvocationHandler {
        private final Object target;
        private final ClassLoader sys;
        private final ClassLoader game;

        Bridge(Object target, ClassLoader sys, ClassLoader game) {
            this.target = target;
            this.sys = sys;
            this.game = game;
        }

        @Override
        public Object invoke(Object proxy, Method method, Object[] args) throws Throwable {
            String name = method.getName();
            if (name.equals("toString")) {
                return "LoaderFixBridge";
            }
            if (name.equals("hashCode")) {
                return Integer.valueOf(System.identityHashCode(proxy));
            }
            if (name.equals("equals")) {
                Object other = (args != null && args.length > 0) ? args[0] : null;
                return Boolean.valueOf(proxy == other);
            }
            if (verbose) {
                System.out.println("[HaswellCore] LoaderFix: >>> invoke " + name + " argc="
                    + (args == null ? 0 : args.length));
            }
            int argc = args == null ? 0 : args.length;
            try {
                Method targetMethod = resolveTargetMethod(method, target.getClass());
                targetMethod.setAccessible(true);
                Object[] converted = null;
                if (args != null) {
                    converted = new Object[argc];
                    for (int i = 0; i < argc; i++) {
                        if (verbose) {
                            System.out.println("[HaswellCore] LoaderFix:   arg[" + i + "]=" + cls(args[i])
                                + " -> param " + targetMethod.getParameterTypes()[i].getName());
                        }
                        converted[i] = conv(args[i], game, sys);
                    }
                }
                if (verbose) {
                    System.out.println("[HaswellCore] LoaderFix:   forwarding to wrapper");
                }
                Object result = targetMethod.invoke(target, converted);
                if (verbose) {
                    System.out.println("[HaswellCore] LoaderFix:   wrapper returned " + cls(result));
                }
                Object back = conv(result, sys, game);
                if (verbose) {
                    System.out.println("[HaswellCore] LoaderFix: <<< " + name + " ok -> " + cls(back));
                }
                return back;
            } catch (InvocationTargetException wrapped) {
                System.out.println("[HaswellCore] LoaderFix: !!! target threw in " + name);
                dump(wrapped.getTargetException());
                throw new RuntimeException("LoaderFix: target threw " + name, wrapped.getTargetException());
            } catch (Throwable bridgeError) {
                System.out.println("[HaswellCore] LoaderFix: !!! bridge error in " + name);
                dump(bridgeError);
                throw new RuntimeException("LoaderFix: bridge error " + name, bridgeError);
            }
        }

        /**
         * Resolves the wrapper-side overload corresponding to the game-side proxy method.
         * Class identity cannot be compared across the two loaders, so parameter and return
         * types are matched by binary name. Prefer an exact return type when compiler bridge
         * methods for a covariant override are also present.
         */
        private static Method resolveTargetMethod(Method sourceMethod, Class<?> targetClass)
                throws NoSuchMethodException {
            Class<?>[] sourceParameters = sourceMethod.getParameterTypes();
            Method best = null;
            int bestScore = Integer.MIN_VALUE;
            for (Method candidate : targetClass.getMethods()) {
                if (!candidate.getName().equals(sourceMethod.getName())
                        || candidate.getParameterTypes().length != sourceParameters.length) {
                    continue;
                }

                Class<?>[] candidateParameters = candidate.getParameterTypes();
                boolean sameParameters = true;
                for (int i = 0; i < sourceParameters.length; i++) {
                    if (!sourceParameters[i].getName().equals(candidateParameters[i].getName())) {
                        sameParameters = false;
                        break;
                    }
                }
                if (!sameParameters) {
                    continue;
                }

                int score = candidate.getReturnType().getName().equals(sourceMethod.getReturnType().getName())
                        ? 4 : 0;
                if (!candidate.isBridge()) {
                    score += 2;
                }
                if (!candidate.isSynthetic()) {
                    score++;
                }
                if (score > bestScore) {
                    best = candidate;
                    bestScore = score;
                }
            }
            if (best == null) {
                throw new NoSuchMethodException(sourceMethod.toGenericString() + " on " + targetClass.getName());
            }
            return best;
        }

        private static String cls(Object value) {
            return value == null ? "null" : value.getClass().getName();
        }

        /**
         * Depth bound for {@link #conv}: legitimate request/response graphs are shallow, and
         * this keeps a pathological graph from ending in a StackOverflowError whose dump is
         * tens of kilobytes of repeated frames.
         */
        private static final int MAX_CONV_DEPTH = 256;

        /** Entry point: fresh identity map and depth counter per top-level conversion. */
        private static Object conv(Object value, ClassLoader from, ClassLoader to) {
            return conv(value, from, to, new IdentityHashMap<Object, Object>(), 0);
        }

        /**
         * Rebuilds {@code value} in the {@code to} classloader: null and boot-loader types
         * ({@code java.*}, {@code javax.*}, {@code sun.*}, {@code com.sun.*} - Strings, boxed
         * primitives, UUIDs, ...) pass through; arrays, enums, maps and lists are rebuilt
         * element-wise; anything else is copied field by field (instances made through
         * {@link #alloc}). Mirrors LoaderFixCore $Bridge.conv.
         *
         * <p>Unlike the original mini-mod, this version is cycle-safe: response object graphs
         * can reference themselves (a wrapper service holds the request, the request holds the
         * service), so every copied container is registered in the identity-based {@code seen}
         * map before its elements are converted, and re-encountered instances resolve to the
         * already-built copy instead of recursing forever. Depth is capped by
         * {@link #MAX_CONV_DEPTH} as a second safety net.</p>
         */
        private static Object conv(Object value, ClassLoader from, ClassLoader to,
                                   Map<Object, Object> seen, int depth) {
            if (value == null) {
                return null;
            }
            Class<?> type = value.getClass();
            String name = type.getName();
            // Boot-loader types are the very same class in every loader, so they must pass
            // through untouched: Strings, boxed primitives (the v49 log showed a
            // java.lang.Integer being field-copied until the depth limit, with "Can not set
            // final int field java.lang.Integer.value to null" on every level), UUIDs, Class
            // objects and friends. Field-copying any of these both mangles the value (a
            // boxed Integer would arrive as 0) and wastes a whole recursion per field.
            if (name.startsWith("java.") || name.startsWith("javax.")
                || name.startsWith("sun.") || name.startsWith("com.sun.")) {
                return value;
            }
            if (depth >= MAX_CONV_DEPTH) {
                convIssue("  conv depth limit at " + name + ", truncating");
                return null;
            }
            try {
                if (type.isArray()) {
                    Class<?> component = type.getComponentType();
                    if (component.isPrimitive() || component == String.class) {
                        return value;
                    }
                    Object[] source = (Object[]) value;
                    Object known = seen.get(value);
                    if (known != null) {
                        return known;
                    }
                    Object[] target = (Object[]) java.lang.reflect.Array.newInstance(
                        to.loadClass(component.getName()), source.length);
                    seen.put(value, target);
                    for (int i = 0; i < source.length; i++) {
                        target[i] = conv(source[i], from, to, seen, depth + 1);
                    }
                    return target;
                }
                if (type.isEnum()) {
                    return enumValueOf(to.loadClass(name), value);
                }
                if (value instanceof Map) {
                    Object known = seen.get(value);
                    if (known != null) {
                        return known;
                    }
                    Map<Object, Object> out = new HashMap<Object, Object>();
                    seen.put(value, out);
                    for (Map.Entry<?, ?> entry : ((Map<?, ?>) value).entrySet()) {
                        out.put(conv(entry.getKey(), from, to, seen, depth + 1),
                            conv(entry.getValue(), from, to, seen, depth + 1));
                    }
                    return out;
                }
                if (value instanceof List) {
                    Object known = seen.get(value);
                    if (known != null) {
                        return known;
                    }
                    List<Object> out = new ArrayList<Object>();
                    seen.put(value, out);
                    for (Object element : (List<?>) value) {
                        out.add(conv(element, from, to, seen, depth + 1));
                    }
                    return out;
                }
                Object known = seen.get(value);
                if (known != null) {
                    return known;
                }
                Class<?> targetClass = to.loadClass(name);
                Object result = alloc(targetClass);
                seen.put(value, result);
                Class<?> sourceClass = type;
                Class<?> targetSoFar = targetClass;
                while (sourceClass != null && sourceClass != Object.class && targetSoFar != null) {
                    for (Field field : sourceClass.getDeclaredFields()) {
                        if (Modifier.isStatic(field.getModifiers())) {
                            continue;
                        }
                        field.setAccessible(true);
                        Field targetField;
                        try {
                            targetField = targetSoFar.getDeclaredField(field.getName());
                        } catch (NoSuchFieldException absent) {
                            continue;
                        }
                        targetField.setAccessible(true);
                        try {
                            targetField.set(result, conv(field.get(value), from, to, seen, depth + 1));
                        } catch (Throwable fieldFailed) {
                            convIssue("  skip field " + name + "#" + field.getName()
                                + ": " + clip(fieldFailed));
                        }
                    }
                    sourceClass = sourceClass.getSuperclass();
                    targetSoFar = targetSoFar.getSuperclass();
                }
                return result;
            } catch (Throwable conversionFailed) {
                convIssue("  conv fail " + name + ": " + clip(conversionFailed));
                return null;
            }
        }

        /** Raw-typed enum lookup: the target enum class comes from the other classloader. */
        @SuppressWarnings({"rawtypes", "unchecked"})
        private static Object enumValueOf(Class<?> type, Object enumValue) {
            Class raw = type;
            return Enum.valueOf(raw, ((Enum) enumValue).name());
        }

        /** Instantiates without relying on a usable public constructor: default ctor, else Unsafe. */
        private static Object alloc(Class<?> type) throws Exception {
            try {
                Constructor<?> ctor = type.getDeclaredConstructor();
                ctor.setAccessible(true);
                return ctor.newInstance();
            } catch (NoSuchMethodException noDefaultCtor) {
                if (unsafe != null) {
                    return allocMethod.invoke(unsafe, type);
                }
                throw noDefaultCtor;
            }
        }
    }
}