package io.github.haswellcore.util.config.converter;

import io.github.haswellcore.util.config.InternalConverter;

import java.lang.reflect.ParameterizedType;
import java.util.HashSet;

/**
 * @author geNAZt (fabian.fassbender42@googlemail.com)
 */
public class Primitive implements Converter {
    private HashSet<String> types = new HashSet<String>() {{
        add("boolean");
        add("char");
        add("byte");
        add("short");
        add("int");
        add("long");
        add("float");
        add("double");
    }};

    private InternalConverter internalConverter;

    public Primitive(InternalConverter internalConverter) {
        this.internalConverter = internalConverter;
    }

    @Override
    public Object toConfig(Class<?> type, Object obj, ParameterizedType parameterizedType) throws Exception {
        return obj;
    }

    @Override
    public Object fromConfig(Class type, Object section, ParameterizedType genericType) throws Exception {
        switch(type.getSimpleName()) {
            case "short":
                return Short.valueOf(numberValue(section, type).shortValue());
            case "byte":
                return Byte.valueOf(numberValue(section, type).byteValue());
            case "float":
                return Float.valueOf(numberValue(section, type).floatValue());
            case "char":
                return (section instanceof Character) ? section : ((String) section).charAt(0);
            default:
                return section;
        }
    }

    private Number numberValue(Object section, Class<?> type) {
        if (!(section instanceof Number)) {
            throw new IllegalArgumentException("Expected a numeric value for " + type.getName()
                + ", got " + (section == null ? "null" : section.getClass().getName()));
        }
        return (Number) section;
    }

    @Override
    public boolean supports(Class<?> type) {
        return types.contains(type.getName());
    }
}
