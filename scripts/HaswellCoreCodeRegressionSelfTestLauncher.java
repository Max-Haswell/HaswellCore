import java.io.File;
import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;

/** Runs the core regression suite in the LaunchClassLoader used by the server runtime. */
public final class HaswellCoreCodeRegressionSelfTestLauncher {
    private static final String LAUNCH_CLASS_LOADER = "net.minecraft.launchwrapper.LaunchClassLoader";
    private static final String PLUGIN_CLASS_LOADER = "org.bukkit.plugin.java.PluginClassLoader";
    private static final String SELF_TEST = "HaswellCoreCodeRegressionSelfTest";

    private HaswellCoreCodeRegressionSelfTestLauncher() {
    }

    public static void main(String[] args) throws Exception {
        ClassLoader systemLoader = ClassLoader.getSystemClassLoader();
        Class<?> launchClassLoaderClass = Class.forName(LAUNCH_CLASS_LOADER, true, systemLoader);
        Constructor<?> constructor = launchClassLoaderClass.getConstructor(URL[].class);
        ClassLoader launchLoader = (ClassLoader) constructor.newInstance((Object) classPathUrls());

        // Keep LaunchWrapper's API classes parent-loaded, just as they are in a normal launch.
        Method addClassLoaderExclusion = launchClassLoaderClass.getMethod("addClassLoaderExclusion", String.class);
        addClassLoaderExclusion.invoke(launchLoader, "net.minecraft.launchwrapper.");
        if (launchLoader.loadClass(LAUNCH_CLASS_LOADER) != launchClassLoaderClass) {
            throw new IllegalStateException("LaunchClassLoader loaded a second copy of its own API class");
        }
        Thread.currentThread().setContextClassLoader(launchLoader);

        Class<?> pluginClassLoader = Class.forName(PLUGIN_CLASS_LOADER, true, launchLoader);
        if (!launchClassLoaderClass.isInstance(pluginClassLoader.getClassLoader())) {
            throw new IllegalStateException("PluginClassLoader is not defined by LaunchClassLoader: "
                    + pluginClassLoader.getClassLoader());
        }

        Class<?> selfTest = Class.forName(SELF_TEST, true, launchLoader);
        if (selfTest.getClassLoader() != launchLoader) {
            throw new IllegalStateException("Core regression self-test was not loaded by LaunchClassLoader");
        }
        System.out.println("Running core regression self-test with " + launchLoader.getClass().getName());
        try {
            Method main = selfTest.getMethod("main", String[].class);
            main.invoke(null, (Object) args);
        } catch (InvocationTargetException failure) {
            Throwable cause = failure.getCause();
            if (cause instanceof Exception) {
                throw (Exception) cause;
            }
            if (cause instanceof Error) {
                throw (Error) cause;
            }
            throw new RuntimeException(cause);
        }
    }

    private static URL[] classPathUrls() throws Exception {
        String classPath = System.getProperty("java.class.path");
        if (classPath == null || classPath.isEmpty()) {
            throw new IllegalStateException("The Java class path is empty");
        }

        String[] entries = classPath.split(java.util.regex.Pattern.quote(File.pathSeparator), -1);
        List<URL> urls = new ArrayList<URL>(entries.length);
        for (String entry : entries) {
            if (!entry.isEmpty()) {
                urls.add(new File(entry).toURI().toURL());
            }
        }
        return urls.toArray(new URL[urls.size()]);
    }
}
