package io.github.haswellcore.bootstrap;

import io.github.haswellcore.HaswellCoreConfigs;

import java.lang.reflect.Field;
import java.util.List;
import java.util.Set;

/**
 * Integration with lwjgl3ify mod when present as optional dependency.
 * This class uses reflection to avoid hard dependency on lwjgl3ify.
 * 
 * IMPORTANT: This must be called BEFORE any enum classes are loaded, as the
 * ExtensibleEnumTransformer checks EarlyConfig.EXTENSIBLE_ENUMS during class transformation.
 */
public class Lwjgl3ifyIntegration {
    
    private static boolean initialized = false;
    private static boolean lwjgl3ifyPresent = false;
    
    /**
     * Attempts to register extensible enums with lwjgl3ify if it's present.
     * This method MUST be called early in the initialization process, before any enum classes are loaded.
     * 
     * This directly adds enums to EarlyConfig.EXTENSIBLE_ENUMS set before the transformer runs.
     */
    public static void registerExtensibleEnums() {
        if (initialized) {
            return;
        }
        initialized = true;
        
        try {
            // Try to load lwjgl3ify's EarlyConfig class
            // Note: EarlyConfig is excluded from LaunchClassLoader, so it loads in the system classloader
            Class<?> earlyConfigClass = Class.forName("me.eigenraven.lwjgl3ify.rfb.EarlyConfig");
            lwjgl3ifyPresent = true;
            
            System.out.println("[HaswellCore] lwjgl3ify detected, registering extensible enums...");
            
            // Get the list of extensible enums from HaswellCore config
            List<String> extensibleEnums = HaswellCoreConfigs.configs.lwjgl3ify_extensibleEnums;
            
            if (extensibleEnums == null || extensibleEnums.isEmpty()) {
                System.out.println("[HaswellCore] No extensible enums configured, skipping registration.");
                return;
            }
            
            // Get the EXTENSIBLE_ENUMS field directly
            Field extensibleEnumsField = earlyConfigClass.getDeclaredField("EXTENSIBLE_ENUMS");
            extensibleEnumsField.setAccessible(true);
            
            @SuppressWarnings("unchecked")
            Set<String> lwjgl3ifyEnums = (Set<String>) extensibleEnumsField.get(null);
            
            // Add all HaswellCore enums to lwjgl3ify's set
            int registered = 0;
            for (String enumClass : extensibleEnums) {
                if (lwjgl3ifyEnums.add(enumClass)) {
                    registered++;
                }
            }
            
            System.out.println("[HaswellCore] Successfully registered " + registered + " extensible enums with lwjgl3ify.");
            System.out.println("[HaswellCore] Total extensible enums: " + lwjgl3ifyEnums.size());
            
        } catch (ClassNotFoundException e) {
            // lwjgl3ify is not present, this is fine
            System.out.println("[HaswellCore] lwjgl3ify not detected, extensible enum registration skipped.");
        } catch (LinkageError e) {
            // An incompatible optional lwjgl3ify or one of its missing dependencies must not abort boot.
            System.err.println("[HaswellCore] lwjgl3ify was found but could not be linked; extensible enum registration skipped:");
            e.printStackTrace();
        } catch (Exception e) {
            System.err.println("[HaswellCore] Error while registering extensible enums with lwjgl3ify:");
            e.printStackTrace();
        }
    }
    
    /**
     * @return true if lwjgl3ify is present and initialized
     */
    public static boolean isLwjgl3ifyPresent() {
        return lwjgl3ifyPresent;
    }
}
