import cpw.mods.fml.common.eventhandler.ASMEventHandler;
import cpw.mods.fml.common.eventhandler.Event;
import cpw.mods.fml.common.eventhandler.IEventListener;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import io.github.haswellcore.api.HaswellCoreEventBus;
import io.github.haswellcore.eventfactory.PluginClassLoaderFactory;

import java.lang.reflect.Method;
import java.util.HashSet;
import java.util.Set;

/** Regression test for interface listener discovery and classloader-safe event dispatch. */
public final class EventBusInterfaceSelfTest {
    public interface InterfaceListener {
        @SubscribeEvent
        void onEvent(Event event);
    }

    public static final class Listener implements InterfaceListener {
        private int calls;

        @Override
        public void onEvent(Event event) {
            calls++;
        }
    }

    public interface StaticInterfaceListener {
        @SubscribeEvent
        static void onEvent(Event event) {
            StaticListenerState.interfaceCalls++;
        }
    }

    public static final class StaticClassListener {
        @SubscribeEvent
        public static void onEvent(Event event) {
            StaticListenerState.classCalls++;
        }
    }

    private static final class HiddenClassListener {
        private int calls;

        public void onEvent(Event event) {
            calls++;
        }
    }

    private static final class HiddenFmlListener {
        private int calls;

        @SubscribeEvent
        public void onEvent(Event event) {
            calls++;
        }
    }

    private static final class HiddenFmlThrowingListener {
        private final IllegalStateException failure = new IllegalStateException("expected handler failure");

        @SubscribeEvent
        public void onEvent(Event event) {
            throw failure;
        }
    }

    private static final class HiddenEvent extends Event {
    }

    public static final class HiddenEventListener {
        private int calls;

        public void onEvent(HiddenEvent event) {
            calls++;
        }
    }

    private static final class StaticListenerState {
        private static int classCalls;
        private static int interfaceCalls;
    }

    public static void main(String[] args) throws Exception {
        Method typesFor = HaswellCoreEventBus.class.getDeclaredMethod("typesFor", Class.class, Set.class);
        typesFor.setAccessible(true);
        Set<Class<?>> visited = new HashSet<Class<?>>();
        typesFor.invoke(null, Listener.class, visited);

        if (!visited.contains(InterfaceListener.class)) {
            throw new AssertionError("Listener interface was not included in the type hierarchy");
        }

        Method listenerMethod = Listener.class.getMethod("onEvent", Event.class);
        boolean annotatedDeclarationFound = false;
        for (Class<?> type : visited) {
            try {
                Method declaration = type.getDeclaredMethod(listenerMethod.getName(), listenerMethod.getParameterTypes());
                if (declaration.isAnnotationPresent(SubscribeEvent.class)) {
                    annotatedDeclarationFound = true;
                    break;
                }
            } catch (NoSuchMethodException ignored) {
            }
        }
        if (!annotatedDeclarationFound) {
            throw new AssertionError("No annotated declaration was found for the listener method");
        }

        // Exercise the same interface-declared Method that HaswellCoreEventBus passes to
        // PluginClassLoaderFactory. Discovery alone cannot catch a bad INVOKEVIRTUAL owner.
        Listener listener = new Listener();
        IEventListener wrapper = new PluginClassLoaderFactory().create(
                InterfaceListener.class.getMethod("onEvent", Event.class), listener);
        wrapper.invoke(new Event());
        if (listener.calls != 1) {
            throw new AssertionError("The wrapper did not invoke the interface listener implementation");
        }

        HiddenClassListener hiddenListener = new HiddenClassListener();
        IEventListener hiddenWrapper = new PluginClassLoaderFactory().create(
                HiddenClassListener.class.getMethod("onEvent", Event.class), hiddenListener);
        hiddenWrapper.invoke(new Event());
        if (hiddenListener.calls != 1) {
            throw new AssertionError("The wrapper did not invoke the public handler on a non-public listener class");
        }

        // Forge's own ASM wrapper used to generate a direct call into this private nested class,
        // which fails at runtime with IllegalAccessError when a world-unload event is posted.
        HiddenFmlListener hiddenFmlListener = new HiddenFmlListener();
        ASMEventHandler fmlHandler = new ASMEventHandler(hiddenFmlListener,
                HiddenFmlListener.class.getMethod("onEvent", Event.class), null);
        fmlHandler.invoke(new Event());
        if (hiddenFmlListener.calls != 1) {
            throw new AssertionError("FML ASMEventHandler did not invoke a public handler on a non-public listener class");
        }

        HiddenFmlThrowingListener throwingListener = new HiddenFmlThrowingListener();
        ASMEventHandler throwingFmlHandler = new ASMEventHandler(throwingListener,
                HiddenFmlThrowingListener.class.getMethod("onEvent", Event.class), null);
        try {
            throwingFmlHandler.invoke(new Event());
            throw new AssertionError("FML ASMEventHandler swallowed an exception from a reflective handler");
        } catch (IllegalStateException actual) {
            if (actual != throwingListener.failure) {
                throw new AssertionError("Reflective fallback changed the original handler exception", actual);
            }
        }

        HiddenEventListener hiddenEventListener = new HiddenEventListener();
        IEventListener hiddenEventWrapper = new PluginClassLoaderFactory().create(
                HiddenEventListener.class.getMethod("onEvent", HiddenEvent.class), hiddenEventListener);
        hiddenEventWrapper.invoke(new HiddenEvent());
        if (hiddenEventListener.calls != 1) {
            throw new AssertionError("The wrapper did not invoke a handler whose event class is non-public");
        }

        HiddenEventListener hiddenFmlEventListener = new HiddenEventListener();
        ASMEventHandler hiddenEventFmlHandler = new ASMEventHandler(hiddenFmlEventListener,
                HiddenEventListener.class.getMethod("onEvent", HiddenEvent.class), null);
        hiddenEventFmlHandler.invoke(new HiddenEvent());
        if (hiddenFmlEventListener.calls != 1) {
            throw new AssertionError("FML ASMEventHandler did not fall back for a non-public event class");
        }

        StaticListenerState.interfaceCalls = 0;
        IEventListener staticInterfaceWrapper = new PluginClassLoaderFactory().create(
                StaticInterfaceListener.class.getMethod("onEvent", Event.class), null);
        staticInterfaceWrapper.invoke(new Event());
        if (StaticListenerState.interfaceCalls != 1) {
            throw new AssertionError("The wrapper did not invoke the static interface listener");
        }

        StaticListenerState.classCalls = 0;
        IEventListener staticClassWrapper = new PluginClassLoaderFactory().create(
                StaticClassListener.class.getMethod("onEvent", Event.class), null);
        staticClassWrapper.invoke(new Event());
        if (StaticListenerState.classCalls != 1) {
            throw new AssertionError("The wrapper did not invoke the static class listener");
        }

        System.out.println("EventBusInterfaceSelfTest: discovery, FML hidden-listener/event fallback, exception propagation, interface/static dispatch, and reflective fallback passed");
    }
}
