package io.github.haswellcore.util.config;

import io.github.haswellcore.util.config.converter.Array;
import io.github.haswellcore.util.config.converter.Config;
import io.github.haswellcore.util.config.converter.Map;
import io.github.haswellcore.util.config.converter.Set;
import io.github.haswellcore.util.config.converter.Converter;
import io.github.haswellcore.util.config.converter.Primitive;

import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Modifier;
import java.lang.reflect.ParameterizedType;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;

/**
 * @author geNAZt (fabian.fassbender42@googlemail.com)
 */
public class InternalConverter {
	private LinkedHashSet<Converter> converters = new LinkedHashSet<>();
	private List<Class> customConverters = new ArrayList<>();

	public InternalConverter() {
		try {
			addConverter(Primitive.class);
			addConverter(Config.class);
			addConverter(io.github.haswellcore.util.config.converter.List.class);
			addConverter(Map.class);
			addConverter(Array.class);
			addConverter(Set.class);
		} catch (InvalidConverterException e) {
			throw new IllegalStateException(e);
		}
	}

	public void addConverter(Class converter) throws InvalidConverterException {
		if (!Converter.class.isAssignableFrom(converter)) {
			throw new InvalidConverterException("Converter does not implement the Interface Converter");
		}

		try {
			Converter converter1 = (Converter) converter.getConstructor(InternalConverter.class).newInstance(this);
			converters.add(converter1);
		} catch (NoSuchMethodException e) {
			throw new InvalidConverterException("Converter does not implement a Constructor which takes the InternalConverter instance", e);
		} catch (InvocationTargetException e) {
			throw new InvalidConverterException("Converter could not be invoked", e);
		} catch (InstantiationException e) {
			throw new InvalidConverterException("Converter could not be instantiated", e);
		} catch (IllegalAccessException e) {
			throw new InvalidConverterException("Converter does not implement a public Constructor which takes the InternalConverter instance", e);
		}
	}

	public Converter getConverter(Class type) {
		for (Converter converter : converters) {
			if (converter.supports(type)) {
				return converter;
			}
		}

		return null;
	}

	private Class<?> getTargetType(Field field, Object currentValue, Converter converter) {
		Class<?> declaredType = field.getType();
		if (converter instanceof Map && java.util.Map.class.isAssignableFrom(declaredType)) {
			return declaredType;
		}
		if (converter instanceof io.github.haswellcore.util.config.converter.List
				&& java.util.List.class.isAssignableFrom(declaredType)) {
			return declaredType;
		}
		if (converter instanceof Set && java.util.Set.class.isAssignableFrom(declaredType)) {
			return declaredType;
		}
		return currentValue.getClass();
	}

	public void fromConfig(YamlConfig config, Field field, ConfigSection root, String path) throws Exception {
		Object obj = field.get(config);

		Converter converter;

		if (obj != null) {
			converter = getConverter(obj.getClass());

			if (converter != null) {
				/*
					If we're trying to assign a value to a static variable
                    then assure there's the "PreserveStatic" annotation on there!
                     */
				if (Modifier.isStatic(field.getModifiers())) {
					if (!field.isAnnotationPresent(PreserveStatic.class)) {
						return;
					}

					PreserveStatic staticConfig = field.getAnnotation(PreserveStatic.class);
					if (!staticConfig.value()) {
						return;
					}

					field.set(null, converter.fromConfig(field.getType(), root.get(path), (field.getGenericType() instanceof ParameterizedType) ? (ParameterizedType) field.getGenericType() : null));
					return;
				}

				field.set(config, converter.fromConfig(getTargetType(field, obj, converter), root.get(path), (field.getGenericType() instanceof ParameterizedType) ? (ParameterizedType) field.getGenericType() : null));
				return;
			} else {
				converter = getConverter(field.getType());
				if (converter != null) {
					/*
					If we're trying to assign a value to a static variable
                    then assure there's the "PreserveStatic" annotation on there!
                     */
					if (Modifier.isStatic(field.getModifiers())) {
						if (!field.isAnnotationPresent(PreserveStatic.class)) {
							return;
						}

						PreserveStatic staticConfig = field.getAnnotation(PreserveStatic.class);
						if (!staticConfig.value()) {
							return;
						}

						field.set(null, converter.fromConfig(field.getType(), root.get(path), (field.getGenericType() instanceof ParameterizedType) ? (ParameterizedType) field.getGenericType() : null));
						return;
					}
					field.set(config, converter.fromConfig(field.getType(), root.get(path), (field.getGenericType() instanceof ParameterizedType) ? (ParameterizedType) field.getGenericType() : null));
					return;
				}
			}
		} else {
			converter = getConverter(field.getType());

			if (converter != null) {
				/*
					If we're trying to assign a value to a static variable
                    then assure there's the "PreserveStatic" annotation on there!
                     */
				if (Modifier.isStatic(field.getModifiers())) {
					if (!field.isAnnotationPresent(PreserveStatic.class)) {
						return;
					}

					PreserveStatic staticConfig = field.getAnnotation(PreserveStatic.class);
					if (!staticConfig.value()) {
						return;
					}

					field.set(null, converter.fromConfig(field.getType(), root.get(path), (field.getGenericType() instanceof ParameterizedType) ? (ParameterizedType) field.getGenericType() : null));
					return;
				}

				field.set(config, converter.fromConfig(field.getType(), root.get(path), (field.getGenericType() instanceof ParameterizedType) ? (ParameterizedType) field.getGenericType() : null));
				return;
			}
		}

		/*
		If we're trying to assign a value to a static variable
		then assure there's the "PreserveStatic" annotation on there!
		 */
		if (Modifier.isStatic(field.getModifiers())) {
			if (!field.isAnnotationPresent(PreserveStatic.class)) {
				return;
			}

			PreserveStatic staticConfig = field.getAnnotation(PreserveStatic.class);
			if (!staticConfig.value()) {
				return;
			}

			field.set(null, root.get(path));
			return;
		}

		field.set(config, root.get(path));
	}

	public void toConfig(YamlConfig config, Field field, ConfigSection root, String path) throws Exception {
		Object obj = field.get(config);

		Converter converter;

		if (obj != null) {
			converter = getConverter(obj.getClass());

			if (converter != null) {
				root.set(path, converter.toConfig(obj.getClass(), obj, (field.getGenericType() instanceof ParameterizedType) ? (ParameterizedType) field.getGenericType() : null));
				return;
			} else {
				converter = getConverter(field.getType());
				if (converter != null) {
					root.set(path, converter.toConfig(field.getType(), obj, (field.getGenericType() instanceof ParameterizedType) ? (ParameterizedType) field.getGenericType() : null));
					return;
				}
			}
		}

		root.set(path, obj);
	}

	public List<Class> getCustomConverters() {
		return new ArrayList<>(customConverters);
	}

	public void addCustomConverter(Class addConverter) throws InvalidConverterException {
		addConverter(addConverter);
		customConverters.add(addConverter);
	}
}
