package io.github.haswellcore.util.config.converter;

import io.github.haswellcore.util.config.InternalConverter;

import java.lang.reflect.ParameterizedType;
import java.util.ArrayList;

/**
 * @author geNAZt (fabian.fassbender42@googlemail.com)
 * @author bibo38
 */
public class Array implements Converter {
    private InternalConverter internalConverter;

    public Array(InternalConverter internalConverter) {
        this.internalConverter = internalConverter;
    }

    @Override
    public Object toConfig(Class<?> type, Object obj, ParameterizedType parameterizedType) throws Exception {
        if (obj == null) {
            return null;
        }
        Class<?> singleType = type.getComponentType();
        Converter conv = internalConverter.getConverter(singleType);
        if(conv == null)
            return obj;

        Object[] ret = new Object[java.lang.reflect.Array.getLength(obj)];
        for(int i = 0; i < ret.length; i++)
            ret[i] = conv.toConfig(singleType, java.lang.reflect.Array.get(obj, i), parameterizedType);
        return ret;
    }

    @Override
    public Object fromConfig(Class type, Object section, ParameterizedType genericType) throws Exception {
        if (type == null || !type.isArray()) {
            throw new IllegalArgumentException("Cannot create an array for non-array type "
                + (type == null ? "null" : type.getName()));
        }
        if (section == null) {
            return null;
        }

        Class<?> singleType = type.getComponentType();
        java.util.List values;

        if (section instanceof java.util.List) {
            values = (java.util.List) section;
        } else if (section.getClass().isArray()) {
            values = new ArrayList(java.lang.reflect.Array.getLength(section));
            for (int i = 0; i < java.lang.reflect.Array.getLength(section); i++) {
                values.add(java.lang.reflect.Array.get(section, i));
            }
        } else {
            throw new IllegalArgumentException("Expected a list or array value for " + type.getName()
                + ", got " + section.getClass().getName());
        }

        Object ret = java.lang.reflect.Array.newInstance(singleType, values.size());
        Converter conv = internalConverter.getConverter(singleType);
        if(conv == null)
            return values.toArray((Object[]) ret);

        for(int i = 0; i < values.size(); i++)
            java.lang.reflect.Array.set(ret, i, conv.fromConfig(singleType, values.get(i), genericType));
        return ret;
    }

    @Override
    public boolean supports(Class<?> type) {
        return type.isArray();
    }
}
