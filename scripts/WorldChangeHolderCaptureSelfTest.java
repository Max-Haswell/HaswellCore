import io.github.haswellcore.util.WorldChangeHolder;
import net.minecraft.init.Blocks;
import net.minecraft.world.World;
import net.minecraft.world.WorldServer;
import org.bukkit.BlockChangeDelegate;

import java.lang.reflect.Field;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;

/** Regression check for capture cleanup after a Bukkit delegate throws. */
public final class WorldChangeHolderCaptureSelfTest {
    private WorldChangeHolderCaptureSelfTest() {
    }

    public static void main(String[] args) throws Exception {
        WorldServer world = allocateWithoutConstructor(WorldServer.class);
        Field snapshots = World.class.getDeclaredField("capturedBlockSnapshots");
        snapshots.setAccessible(true);
        snapshots.set(world, new ArrayList<Object>());

        WorldChangeHolder holder = new WorldChangeHolder(world);
        WorldChangeHolder.CaptureContext context = holder.startCapture();
        holder.setBlock(1, 64, 1, Blocks.stone, 0, 3);

        final boolean[] delegateCalled = new boolean[1];
        BlockChangeDelegate delegate = (BlockChangeDelegate) Proxy.newProxyInstance(
                BlockChangeDelegate.class.getClassLoader(), new Class<?>[]{BlockChangeDelegate.class},
                new InvocationHandler() {
                    @Override
                    public Object invoke(Object proxy, Method method, Object[] args) {
                        if ("setTypeIdAndData".equals(method.getName())) {
                            delegateCalled[0] = true;
                            throw new IllegalStateException("synthetic delegate failure");
                        }
                        return defaultValue(method.getReturnType());
                    }
                });
        context.notifyDelegate(delegate);

        boolean propagated = false;
        try {
            context.close();
        } catch (IllegalStateException expected) {
            propagated = "synthetic delegate failure".equals(expected.getMessage());
        }
        check("delegate failure is propagated", propagated && delegateCalled[0]);
        check("failed capture disables block capture", !world.captureAndProxyBlocks);
        check("failed capture clears its block changes", !context.hasChanges());

        WorldChangeHolder.CaptureContext next = holder.startCapture();
        check("a new capture starts without stale changes", !next.hasChanges());
        next.close();
        check("the fresh capture closes cleanly", !world.captureAndProxyBlocks);
        System.out.println("WorldChangeHolderCaptureSelfTest: all 5 checks passed");
    }

    @SuppressWarnings("unchecked")
    private static <T> T allocateWithoutConstructor(Class<T> type) throws Exception {
        Class<?> unsafeType = Class.forName("sun.misc.Unsafe");
        Field singleton = unsafeType.getDeclaredField("theUnsafe");
        singleton.setAccessible(true);
        Object unsafe = singleton.get(null);
        return (T) unsafeType.getMethod("allocateInstance", Class.class).invoke(unsafe, type);
    }

    private static Object defaultValue(Class<?> type) {
        if (!type.isPrimitive() || type == Void.TYPE) {
            return null;
        }
        if (type == Boolean.TYPE) {
            return Boolean.FALSE;
        }
        if (type == Character.TYPE) {
            return Character.valueOf('\0');
        }
        if (type == Byte.TYPE) {
            return Byte.valueOf((byte) 0);
        }
        if (type == Short.TYPE) {
            return Short.valueOf((short) 0);
        }
        if (type == Integer.TYPE) {
            return Integer.valueOf(0);
        }
        if (type == Long.TYPE) {
            return Long.valueOf(0L);
        }
        if (type == Float.TYPE) {
            return Float.valueOf(0.0F);
        }
        if (type == Double.TYPE) {
            return Double.valueOf(0.0D);
        }
        return null;
    }

    private static void check(String label, boolean condition) {
        if (!condition) {
            throw new AssertionError("FAIL " + label);
        }
        System.out.println("PASS " + label);
    }
}
