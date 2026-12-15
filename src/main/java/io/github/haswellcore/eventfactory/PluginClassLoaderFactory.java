package io.github.haswellcore.eventfactory;

import cpw.mods.fml.common.eventhandler.Event;
import cpw.mods.fml.common.eventhandler.IEventListener;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Type;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.security.ProtectionDomain;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

import static org.objectweb.asm.Opcodes.*;

public class PluginClassLoaderFactory {
    private static final AtomicInteger IDs = new AtomicInteger();
    // Store generated wrappers with their declaring class rather than in a global strong map.
    // A global Method -> Class map would retain plugin classes and their classloaders after /reload.
    private static final ClassValue<ConcurrentHashMap<Method, Class<?>>> cache =
            new ClassValue<ConcurrentHashMap<Method, Class<?>>>() {
                @Override
                protected ConcurrentHashMap<Method, Class<?>> computeValue(Class<?> type) {
                    return new ConcurrentHashMap<Method, Class<?>>();
                }
            };
    private static final String HANDLER_DESC = Type.getInternalName(IEventListener.class);
    private static final String HANDLER_FUNC_DESC = Type.getMethodDescriptor(Type.VOID_TYPE, Type.getType(Event.class));

    public IEventListener create(Method method, Object target) throws InstantiationException, IllegalAccessException, IllegalArgumentException, InvocationTargetException, NoSuchMethodException, SecurityException {
        validateCallback(method);
        if (!isBytecodeAccessible(method)) {
            if (!method.isAccessible()) {
                method.setAccessible(true);
            }
            return new ReflectiveEventListener(method, target);
        }

        Class<?> cls = createWrapper(method);
        if (Modifier.isStatic(method.getModifiers()))
            return (IEventListener)cls.getDeclaredConstructor().newInstance();
        else
            return (IEventListener)cls.getConstructor(Object.class).newInstance(target);
    }

    public Class<?> createWrapper(Method callback) {
        validateCallback(callback);
        ConcurrentHashMap<Method, Class<?>> methodCache = cache.get(callback.getDeclaringClass());
        Class<?> cached = methodCache.get(callback);
        if (cached != null) {
            return cached;
        }

        ClassWriter cw = new ClassWriter(0);
        MethodVisitor mv;

        boolean isStatic = Modifier.isStatic(callback.getModifiers());
        boolean isInterface = callback.getDeclaringClass().isInterface();
        String name = getUniqueName(callback);
        String desc = name.replace('.', '/');
        String instType = Type.getInternalName(callback.getDeclaringClass());
        String eventType = Type.getInternalName(callback.getParameterTypes()[0]);

        int classVersion = isStatic && isInterface ? V1_8 : V1_6;
        cw.visit(classVersion, ACC_PUBLIC | ACC_SUPER, desc, null, "java/lang/Object", new String[]{HANDLER_DESC});

        cw.visitSource(".dynamic", null);
        {
            if (!isStatic)
                cw.visitField(ACC_PUBLIC, "instance", "Ljava/lang/Object;", null, null).visitEnd();
        }
        {
            mv = cw.visitMethod(ACC_PUBLIC, "<init>", isStatic ? "()V" : "(Ljava/lang/Object;)V", null, null);
            mv.visitCode();
            mv.visitVarInsn(ALOAD, 0);
            mv.visitMethodInsn(INVOKESPECIAL, "java/lang/Object", "<init>", "()V", false);
            if (!isStatic) {
                mv.visitVarInsn(ALOAD, 0);
                mv.visitVarInsn(ALOAD, 1);
                mv.visitFieldInsn(PUTFIELD, desc, "instance", "Ljava/lang/Object;");
            }
            mv.visitInsn(RETURN);
            mv.visitMaxs(2, 2);
            mv.visitEnd();
        }
        {
            mv = cw.visitMethod(ACC_PUBLIC, "invoke", HANDLER_FUNC_DESC, null, null);
            mv.visitCode();
            if (!isStatic) {
                mv.visitVarInsn(ALOAD, 0);
                mv.visitFieldInsn(GETFIELD, desc, "instance", "Ljava/lang/Object;");
                mv.visitTypeInsn(CHECKCAST, instType);
            }
            mv.visitVarInsn(ALOAD, 1);
            mv.visitTypeInsn(CHECKCAST, eventType);
            int invokeOpcode = isStatic ? INVOKESTATIC : (isInterface ? INVOKEINTERFACE : INVOKEVIRTUAL);
            mv.visitMethodInsn(invokeOpcode, instType, callback.getName(), Type.getMethodDescriptor(callback), isInterface);
            mv.visitInsn(RETURN);
            mv.visitMaxs(2, 2);
            mv.visitEnd();
        }
        cw.visitEnd();
        byte[] bytes = cw.toByteArray();

        PluginASMClassLoader LOADER = new PluginASMClassLoader(callback.getDeclaringClass().getClassLoader(), callback.getDeclaringClass().getProtectionDomain());
        Class<?> ret = LOADER.define(name, bytes);
        Class<?> raced = methodCache.putIfAbsent(callback, ret);
        return raced == null ? ret : raced;
    }

    private static void validateCallback(Method callback) {
        if (callback == null) {
            throw new IllegalArgumentException("callback must not be null");
        }
        Class<?>[] parameterTypes = callback.getParameterTypes();
        if (parameterTypes.length != 1 || !Event.class.isAssignableFrom(parameterTypes[0])) {
            throw new IllegalArgumentException("Event handler must take exactly one Event argument: " + callback);
        }
    }

    /**
     * Generated wrappers live in a child classloader, so they cannot directly reference a
     * non-public listener or event class even when the handler method is public. Use reflection
     * for those callbacks; keep the direct bytecode fast path for ordinary public listeners.
     */
    private static boolean isBytecodeAccessible(Method callback) {
        return Modifier.isPublic(callback.getModifiers())
                && isBytecodeAccessibleType(callback.getDeclaringClass())
                && isBytecodeAccessibleType(callback.getParameterTypes()[0]);
    }

    private static boolean isBytecodeAccessibleType(Class<?> type) {
        if (type.isArray()) {
            return isBytecodeAccessibleType(type.getComponentType());
        }
        for (Class<?> enclosing = type; enclosing != null; enclosing = enclosing.getEnclosingClass()) {
            if (!Modifier.isPublic(enclosing.getModifiers())) {
                return false;
            }
        }
        return true;
    }

    private static final class ReflectiveEventListener implements IEventListener {
        private final Method callback;
        private final Object target;

        private ReflectiveEventListener(Method callback, Object target) {
            this.callback = callback;
            this.target = target;
        }

        @Override
        public void invoke(Event event) {
            try {
                callback.invoke(target, event);
            } catch (InvocationTargetException failure) {
                throw PluginClassLoaderFactory.<RuntimeException>throwUnchecked(failure.getCause());
            } catch (IllegalAccessException failure) {
                throw new IllegalStateException("Cannot invoke event handler " + callback, failure);
            }
        }
    }

    @SuppressWarnings("unchecked")
    private static <T extends Throwable> RuntimeException throwUnchecked(Throwable failure) throws T {
        throw (T) failure;
    }

    public String getUniqueName(Method callback) {
        return String.format("%s_%d_%s_%s_%s",
                getClass().getName(),
                IDs.incrementAndGet(),
                callback.getDeclaringClass().getSimpleName(),
                callback.getName(),
                callback.getParameterTypes()[0].getSimpleName());
    }

    private static class PluginASMClassLoader extends ClassLoader {
        private final ProtectionDomain protectionDomain;

        private PluginASMClassLoader(ClassLoader classLoader, ProtectionDomain protectionDomain) {
            super(classLoader);
            this.protectionDomain = protectionDomain;
        }

        public Class<?> define(String name, byte[] data) {
            return defineClass(name, data, 0, data.length, protectionDomain);
        }
    }
}
