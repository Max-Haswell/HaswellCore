package io.github.haswellcore.util.config.converter;

import io.github.haswellcore.util.config.InternalConverter;

import java.lang.reflect.Constructor;
import java.lang.reflect.Modifier;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.lang.reflect.TypeVariable;
import java.lang.reflect.WildcardType;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.TreeSet;

public class Set implements Converter {
    private InternalConverter internalConverter;

    public Set(InternalConverter internalConverter) {
        this.internalConverter = internalConverter;
    }

    @Override
    public Object toConfig(Class<?> type, Object obj, ParameterizedType genericType) throws Exception {
        if (obj == null) {
            return null;
        }
        java.util.Set<Object> values = (java.util.Set<Object>) obj;
        java.util.List newList = new ArrayList();

        for (Object val : values) {
            if (val == null) {
                newList.add(null);
                continue;
            }

            Converter converter = internalConverter.getConverter(val.getClass());
            if (converter != null)
                newList.add(converter.toConfig(val.getClass(), val, null));
            else
                newList.add(val);
        }

        return newList;
    }

    @Override
    public Object fromConfig(Class type, Object section, ParameterizedType genericType) throws Exception {
        if (type == null || !java.util.Set.class.isAssignableFrom(type)) {
            throw new IllegalArgumentException("Cannot create a set for non-set type "
                + (type == null ? "null" : type.getName()));
        }
        if (section == null) {
            return null;
        }
        if (!(section instanceof java.util.List)) {
            throw new IllegalArgumentException("Expected a list value for "
                + (type == null ? "null" : type.getName()) + ", got " + section.getClass().getName());
        }

        java.util.List<Object> values = (java.util.List<Object>) section;
        java.util.Set<Object> newSet = createSet(type);
        Type elementType = getElementType(genericType);
        Class<?> elementClass = getRawClass(elementType);
        Converter converter = elementClass == null ? null : internalConverter.getConverter(elementClass);

        if (converter == null) {
            newSet.addAll(values);
            return newSet;
        }

        ParameterizedType elementParameters = getParameterizedType(elementType);
        for (Object value : values) {
            newSet.add(value == null ? null : converter.fromConfig(elementClass, value, elementParameters));
        }
        return newSet;
    }

    private java.util.Set<Object> createSet(Class<?> type) throws Exception {
        if (type == null || !java.util.Set.class.isAssignableFrom(type)) {
            throw new IllegalArgumentException("Cannot create a set for non-set type "
                + (type == null ? "null" : type.getName()));
        }

        if (type.isInterface() || Modifier.isAbstract(type.getModifiers())) {
            if (type.isAssignableFrom(LinkedHashSet.class)) {
                return new LinkedHashSet<Object>();
            }
            if (type.isAssignableFrom(TreeSet.class)) {
                return new TreeSet<Object>();
            }
            throw new IllegalArgumentException("No default set implementation is assignable to " + type.getName());
        }

        try {
            Constructor<?> constructor = type.getDeclaredConstructor();
            constructor.setAccessible(true);
            return (java.util.Set<Object>) constructor.newInstance();
        } catch (Exception failure) {
            throw new IllegalArgumentException("Cannot instantiate set type " + type.getName()
                + "; provide a no-argument constructor", failure);
        }
    }

    private Type getElementType(ParameterizedType genericType) {
        return genericType != null && genericType.getActualTypeArguments().length > 0
            ? genericType.getActualTypeArguments()[0]
            : null;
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
        return java.util.Set.class.isAssignableFrom(type);
    }
}
