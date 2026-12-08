import cpw.mods.fml.common.eventhandler.Event;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import io.github.haswellcore.api.HaswellCoreEventBus;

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
        @Override
        public void onEvent(Event event) {
        }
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

        System.out.println("EventBusInterfaceSelfTest: interface listener discovery passed");
    }
}
