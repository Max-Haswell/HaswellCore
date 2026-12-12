package io.github.haswellcore.util.config.converter;

import io.github.haswellcore.util.config.ConfigSection;
import io.github.haswellcore.util.config.InternalConverter;

import java.lang.reflect.Constructor;
import java.lang.reflect.Modifier;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.lang.reflect.TypeVariable;
import java.lang.reflect.WildcardType;
import java.util.LinkedHashMap;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentSkipListMap;

/**
 * @author geNAZt (fabian.fassbender42@googlemail.com)
 */
public class Map implements Converter {
    private InternalConverter internalConverter;

    public Map(InternalConverter internalConverter) {
        this.internalConverter = internalConverter;
    }

    @Override
    public Object toConfig(Class<?> type, Object obj, ParameterizedType genericType) throws Exception {
        if (obj == null) {
            return null;
        }
        java.util.Map<Object, Object> values = (java.util.Map<Object, Object>) obj;
        java.util.Map<Object, Object> converted = new LinkedHashMap<Object, Object>();

        for (java.util.Map.Entry<Object, Object> entry : values.entrySet()) {
            Object value = entry.getValue();
            if (value == null) {
                converted.put(entry.getKey(), null);
                continue;
            }

            Class clazz = value.getClass();
            Converter converter = internalConverter.getConverter(clazz);
            converted.put(entry.getKey(), (converter != null)
                ? converter.toConfig(clazz, value, null)
                : value);
        }

        return converted;
    }

    @Override
    public Object fromConfig(Class type, Object section, ParameterizedType genericType) throws Exception {
        if (type == null || !java.util.Map.class.isAssignableFrom(type)) {
            throw new IllegalArgumentException("Cannot create a map for non-map type "
                + (type == null ? "null" : type.getName()));
        }
        if (section == null && genericType == null) {
            return null;
        }

        java.util.Map result = createMap(type);
        java.util.Map<?, ?> values;
        if (section == null) {
            values = java.util.Collections.emptyMap();
        } else if (section instanceof java.util.Map) {
            values = (java.util.Map<?, ?>) section;
        } else if (section instanceof ConfigSection) {
            values = ((ConfigSection) section).getValues(true);
        } else {
            throw new IllegalArgumentException("Expected a map value for " + type.getName()
                + ", got " + section.getClass().getName());
        }

        if (genericType == null || genericType.getActualTypeArguments().length != 2) {
            result.putAll(values);
            return result;
        }

        Type[] arguments = genericType.getActualTypeArguments();
        Class<?> keyClass = getRawClass(arguments[0]);
        Class<?> valueClass = getRawClass(arguments[1]);
        ParameterizedType valueParameters = getParameterizedType(arguments[1]);
        Converter converter = valueClass == null ? null : internalConverter.getConverter(valueClass);

        for (java.util.Map.Entry<?, ?> entry : values.entrySet()) {
            Object key = convertKey(keyClass, entry.getKey());
            Object value = entry.getValue();
            result.put(key, value == null || converter == null
                ? value
                : converter.fromConfig(valueClass, value, valueParameters));
        }
        return result;
    }

    private java.util.Map createMap(Class<?> type) throws Exception {
        if (type == null || !java.util.Map.class.isAssignableFrom(type)) {
            throw new IllegalArgumentException("Cannot create a map for non-map type "
                + (type == null ? "null" : type.getName()));
        }

        if (type.isInterface() || Modifier.isAbstract(type.getModifiers())) {
            if (type.isAssignableFrom(LinkedHashMap.class)) {
                return new LinkedHashMap();
            }
            if (type.isAssignableFrom(TreeMap.class)) {
                return new TreeMap();
            }
            if (type.isAssignableFrom(ConcurrentHashMap.class)) {
                return new ConcurrentHashMap();
            }
            if (type.isAssignableFrom(ConcurrentSkipListMap.class)) {
                return new ConcurrentSkipListMap();
            }
            throw new IllegalArgumentException("No default map implementation is assignable to " + type.getName());
        }

        try {
            Constructor<?> constructor = type.getDeclaredConstructor();
            constructor.setAccessible(true);
            return (java.util.Map) constructor.newInstance();
        } catch (Exception failure) {
            throw new IllegalArgumentException("Cannot instantiate map type " + type.getName()
                + "; provide a no-argument constructor", failure);
        }
    }

    private Object convertKey(Class<?> keyClass, Object key) {
        if (key == null || keyClass == null || keyClass.isInstance(key)) {
            return key;
        }

        String text = key.toString();
        if (keyClass.equals(Integer.class)) {
            return Integer.valueOf(text);
        } else if (keyClass.equals(Short.class)) {
            return Short.valueOf(text);
        } else if (keyClass.equals(Byte.class)) {
            return Byte.valueOf(text);
        } else if (keyClass.equals(Float.class)) {
            return Float.valueOf(text);
        } else if (keyClass.equals(Double.class)) {
            return Double.valueOf(text);
        } else if (keyClass.equals(Long.class)) {
            return Long.valueOf(text);
        }
        return key;
    }

    private Class<?> getRawClass(Type type) {
        if (type instanceof Class) {
            return (Class<?>) type;
        }
        if (type instanceof ParameterizedType && ((ParameterizedType) type).getRawType() instanceof Class) {
            return (Class<?>) ((ParameterizedType) type).getRawType();
        }
        if (type instanceof WildcardType) {
            Type[] upperBounds = ((WildcardType) type).getUpperBounds();
            return upperBounds.length == 0 ? Object.class : getRawClass(upperBounds[0]);
        }
        if (type instanceof TypeVariable) {
            Type[] bounds = ((TypeVariable<?>) type).getBounds();
            return bounds.length == 0 ? Object.class : getRawClass(bounds[0]);
        }
        return null;
    }

    private ParameterizedType getParameterizedType(Type type) {
        if (type instanceof ParameterizedType) {
            return (ParameterizedType) type;
        }
        if (type instanceof WildcardType) {
            Type[] upperBounds = ((WildcardType) type).getUpperBounds();
            return upperBounds.length == 0 ? null : getParameterizedType(upperBounds[0]);
        }
        if (type instanceof TypeVariable) {
            Type[] bounds = ((TypeVariable<?>) type).getBounds();
            return bounds.length == 0 ? null : getParameterizedType(bounds[0]);
        }
        return null;
    }

    @Override
    public boolean supports(Class<?> type) {
        return java.util.Map.class.isAssignableFrom(type);
    }
}
