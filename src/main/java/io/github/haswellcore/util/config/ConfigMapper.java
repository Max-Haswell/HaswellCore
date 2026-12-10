package io.github.haswellcore.util.config;

import io.github.haswellcore.util.config.converter.Converter;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.HashMap;
import java.util.Map;

/**
 * @author geNAZt (fabian.fassbender42@googlemail.com)
 */
public class ConfigMapper extends BaseConfigMapper {
	public Map<String, Object> saveToMap(Class clazz) throws Exception {
		ConfigSection result = new ConfigSection();

		Class<?> parent = clazz.getSuperclass();
		if (shouldMapSuperclass(parent)) {
			Map<String, Object> inherited = saveToMap(parent);
			result.getRawMap().putAll(ConfigSection.convertFromMap(inherited).getRawMap());
		}

		for (Field field : clazz.getDeclaredFields()) {
			if (doSkip(field)) {
				continue;
			}

			if (Modifier.isPrivate(field.getModifiers())) {
				field.setAccessible(true);
			}

			try {
				putPath(result, pathFor(field), field.get(this));
			} catch (IllegalAccessException ignored) {
			}
		}

		@SuppressWarnings("unchecked")
		Map<String, Object> returnMap = (Map) result.getValues(true);
		Converter mapConverter = converter.getConverter(Map.class);
		return (Map<String, Object>) mapConverter.toConfig(HashMap.class, returnMap, null);
	}

	public void loadFromMap(Map section, Class clazz) throws Exception {
		Class<?> parent = clazz.getSuperclass();
		if (shouldMapSuperclass(parent)) {
			loadFromMap(section, parent);
		}

		ConfigSection root = ConfigSection.convertFromMap(section);
		for (Field field : clazz.getDeclaredFields()) {
			if (doSkip(field)) {
				continue;
			}

			if (Modifier.isPrivate(field.getModifiers())) {
				field.setAccessible(true);
			}

			converter.fromConfig((YamlConfig) this, field, root, pathFor(field));
		}
	}

	private boolean shouldMapSuperclass(Class<?> parent) {
		return parent != null && parent != YamlConfig.class && parent != Object.class;
	}

	/** The same path rule must be used by both nested-config serialization and loading. */
	private String pathFor(Field field) {
		return configPathFor(field);
	}

	/** Stores dotted config paths as nested map entries so they can be read back the same way. */
	private void putPath(ConfigSection root, String path, Object value) {
		String[] nodes = path.split("\\.", -1);
		ConfigSection section = root;
		for (int i = 0; i < nodes.length - 1; i++) {
			section = section.create(nodes[i]);
		}

		String key = nodes[nodes.length - 1];
		Map<Object, Object> values = section.getRawMap();
		Object existing = values.get(key);
		if (values.containsKey(key)
				&& ((existing instanceof ConfigSection) != (value instanceof ConfigSection))) {
			throw new IllegalArgumentException("Config field path '" + path
				+ "' conflicts with an existing nested section or scalar value");
		}
		if (existing instanceof ConfigSection && existing != value) {
			throw new IllegalArgumentException("Config field path '" + path
				+ "' would replace an existing nested section");
		}
		values.put(key, value);
	}
}
