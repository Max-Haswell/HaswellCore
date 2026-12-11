import cpw.mods.fml.common.eventhandler.Event;
import cpw.mods.fml.common.eventhandler.IEventListener;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import io.github.haswellcore.api.HaswellCoreEventBus;
import io.github.haswellcore.eventfactory.PluginClassLoaderFactory;

import java.lang.reflect.Method;
import java.util.HashSet;
import java.util.Set;

/** Regression test for discovering @SubscribeEvent methods declared by listener interfaces. */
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

        System.out.println("EventBusInterfaceSelfTest: discovery and interface/static dispatch passed");
    }
}
