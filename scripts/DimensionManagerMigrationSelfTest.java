import net.minecraftforge.common.DimensionManager;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.Arrays;

/** Runtime regression checks for sparse DimensionManager NBT, using the server's mapped NBT class. */
public final class DimensionManagerMigrationSelfTest {
    private static int failures;

    public static void main(String[] args) throws Exception {
        DimensionManager.init();

        Object legacy = newDimensionDataTag();
        setIntArray(legacy, "DimensionArray", new int[] {(1 << 1) | (1 << 31), 1});
        loadDimensionDataMap(legacy);

        Object migrated = saveDimensionDataMap();
        check("legacy DimensionArray migrates to sorted UsedIDs",
                Arrays.equals(new int[] {1, 31, 32}, getIntArray(migrated, "UsedIDs")));
        check("new saves do not emit the dense legacy array",
                getIntArray(migrated, "DimensionArray").length == 0);

        Object sparse = newDimensionDataTag();
        setIntArray(sparse, "UsedIDs", new int[] {Integer.MAX_VALUE, 32, 1, 31});
        loadDimensionDataMap(sparse);
        check("sparse high IDs round-trip without dense padding",
                Arrays.equals(new int[] {1, 31, 32, Integer.MAX_VALUE},
                        getIntArray(saveDimensionDataMap(), "UsedIDs")));

        loadDimensionDataMap(legacy);
        int allocated = DimensionManager.getNextFreeDimId();
        check("dimension allocation skips the registered vanilla IDs", allocated != 0 && allocated != 1);

        loadDimensionDataMap(legacy);
        int reservedId = DimensionManager.getNextFreeDimId();
        DimensionManager.registerDimension(reservedId, 0);
        DimensionManager.unregisterDimension(reservedId);
        int[] afterUnregister = getIntArray(saveDimensionDataMap(), "UsedIDs");
        check("unregistered dimension IDs remain reserved",
                Arrays.binarySearch(afterUnregister, reservedId) >= 0
                        && DimensionManager.getNextFreeDimId() != reservedId);
        loadDimensionDataMap(null);

        if (failures != 0) {
            System.err.println("DimensionManagerMigrationSelfTest: " + failures + " failure(s)");
            System.exit(1);
        }
        System.out.println("DimensionManagerMigrationSelfTest: all checks passed");
    }

    private static Class<?> dimensionDataTagType() throws Exception {
        return DimensionManager.class.getMethod("saveDimensionDataMap").getReturnType();
    }

    private static Object newDimensionDataTag() throws Exception {
        Constructor<?> constructor = dimensionDataTagType().getDeclaredConstructor();
        constructor.setAccessible(true);
        return constructor.newInstance();
    }

    private static Object saveDimensionDataMap() throws Exception {
        return DimensionManager.class.getMethod("saveDimensionDataMap").invoke(null);
    }

    private static void loadDimensionDataMap(Object compoundTag) throws Exception {
        Method method = DimensionManager.class.getMethod("loadDimensionDataMap", dimensionDataTagType());
        method.invoke(null, compoundTag);
    }

    private static void setIntArray(Object compoundTag, String key, int[] value) throws Exception {
        Method method = findNbtMethod(compoundTag.getClass(), Void.TYPE, String.class, int[].class);
        method.invoke(compoundTag, key, value);
    }

    private static int[] getIntArray(Object compoundTag, String key) throws Exception {
        Method method = findNbtMethod(compoundTag.getClass(), int[].class, String.class);
        return (int[]) method.invoke(compoundTag, key);
    }

    private static Method findNbtMethod(Class<?> owner, Class<?> returnType,
                                        Class<?>... parameterTypes) throws NoSuchMethodException {
        for (Method method : owner.getMethods()) {
            if (method.getReturnType() == returnType
                    && Arrays.equals(method.getParameterTypes(), parameterTypes)) {
                method.setAccessible(true);
                return method;
            }
        }
        throw new NoSuchMethodException(owner.getName() + " " + Arrays.toString(parameterTypes));
    }

    private static void check(String message, boolean passed) {
        if (passed) {
            System.out.println("PASS " + message);
        } else {
            failures++;
            System.err.println("FAIL " + message);
        }
    }
}
