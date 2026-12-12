package io.github.haswellcore.util.config.converter;

import io.github.haswellcore.util.config.InternalConverter;
import io.github.haswellcore.util.config.ConfigSection;
import io.github.haswellcore.util.config.YamlConfig;

import java.lang.reflect.Constructor;
import java.lang.reflect.Modifier;
import java.lang.reflect.ParameterizedType;
import java.util.Collections;
import java.util.Map;

/**
 * @author geNAZt (fabian.fassbender42@googlemail.com)
 */
public class Config implements Converter {
    private InternalConverter internalConverter;

    public Config(InternalConverter internalConverter) {
        this.internalConverter = internalConverter;
    }

    @Override
    public Object toConfig(Class<?> type, Object obj, ParameterizedType parameterizedType) throws Exception {
        if (obj == null) {
            return null;
        }
        return (obj instanceof Map) ? obj : ((YamlConfig) obj).saveToMap(obj.getClass());
    }

    @Override
    public Object fromConfig(Class type, Object section, ParameterizedType genericType) throws Exception {
        YamlConfig obj = (YamlConfig) newInstance(type);

        // Inject Converter stack into subconfig
        for (Class aClass : internalConverter.getCustomConverters()) {
            obj.addConverter(aClass);
        }

        Map values;
        if (section instanceof Map) {
            values = (Map) section;
        } else if (section instanceof ConfigSection) {
            values = ((ConfigSection) section).getRawMap();
        } else if (section == null) {
            // A missing nested section means "use the nested config's own defaults".
            values = Collections.emptyMap();
        } else {
            throw new IllegalArgumentException("Expected a map or config section for "
                + type.getName() + ", got " + section.getClass().getName());
        }

        obj.loadFromMap(values, type);
        return obj;
    }
    
    // Recursively constructs non-static member classes; static nested classes use their no-arg constructor.
    public Object newInstance(Class type) throws Exception {
        Class enclosingClass = type.getEnclosingClass();
        if (type.isMemberClass() && enclosingClass != null
                && !Modifier.isStatic(type.getModifiers())) {
            Object instanceOfEnclosingClass = newInstance(enclosingClass);
            Constructor constructor = type.getDeclaredConstructor(enclosingClass);
            constructor.setAccessible(true);
            return constructor.newInstance(instanceOfEnclosingClass);
        }

        Constructor constructor = type.getDeclaredConstructor();
        constructor.setAccessible(true);
        return constructor.newInstance();
    }

    @Override
    public boolean supports(Class<?> type) {
        return YamlConfig.class.isAssignableFrom(type);
    }
}
