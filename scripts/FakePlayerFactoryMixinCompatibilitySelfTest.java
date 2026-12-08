import java.lang.reflect.Field;
import java.lang.reflect.Modifier;

/** Ensures Hodgepodge's @Shadow field remains available after the per-world cache fix. */
public final class FakePlayerFactoryMixinCompatibilitySelfTest {
    private static final String FACTORY = "net.minecraftforge.common.util.FakePlayerFactory";
    private static final String LEGACY_FIELD = "MINECRAFT_PLAYER";
    private static final String FAKE_PLAYER = "net.minecraftforge.common.util.FakePlayer";

    private FakePlayerFactoryMixinCompatibilitySelfTest() {}

    public static void main(String[] args) throws Exception {
        ClassLoader loader = Thread.currentThread().getContextClassLoader();
        Class<?> factory = Class.forName(FACTORY, false, loader);
        Field legacyField = factory.getDeclaredField(LEGACY_FIELD);
        int modifiers = legacyField.getModifiers();

        if (!Modifier.isPrivate(modifiers) || !Modifier.isStatic(modifiers) || Modifier.isFinal(modifiers)) {
            throw new AssertionError("MINECRAFT_PLAYER must remain private, mutable, and static for Hodgepodge @Shadow");
        }
        if (!FAKE_PLAYER.equals(legacyField.getType().getName())) {
            throw new AssertionError("MINECRAFT_PLAYER must retain the FakePlayer field descriptor");
        }
        System.out.println("FAKE PLAYER MIXIN COMPATIBILITY OK: legacy MINECRAFT_PLAYER @Shadow field is present");
    }
}
