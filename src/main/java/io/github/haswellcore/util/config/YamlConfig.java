package io.github.haswellcore.util.config;

import java.io.File;
import java.io.IOException;
import java.lang.annotation.Annotation;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;

public class YamlConfig extends ConfigMapper implements IConfig {
	public YamlConfig() {

	}

	public YamlConfig(String filename) {
		CONFIG_FILE = new File(filename + (filename.endsWith(".yml") ? "" : ".yml"));
	}

	@Override
	public void save() throws InvalidConfigurationException {
		if (CONFIG_FILE == null) {
			throw new IllegalArgumentException("Saving a config without given File");
		}

		if (root == null) {
			root = new ConfigSection();
		}

		clearComments();

		internalSave(getClass());
		saveToYaml();
	}

	private void internalSave(Class clazz) throws InvalidConfigurationException {
		if (clazz != YamlConfig.class && clazz.getSuperclass() != null
				&& !clazz.getSuperclass().equals(YamlConfig.class)) {
			internalSave(clazz.getSuperclass());
		}

		for (Field field : clazz.getDeclaredFields()) {
			if (doSkip(field)) {
				continue;
			}

			String path = configPathFor(field);

			ArrayList<String> comments = new ArrayList<>();
			for (Annotation annotation : field.getAnnotations()) {
				if (annotation instanceof Comment) {
					Comment comment = (Comment) annotation;
					comments.add(comment.value());

				}

				if (annotation instanceof Comments) {
					Comments comment = (Comments) annotation;
					comments.addAll(Arrays.asList(comment.value()));
				}
			}

			if (field.isAnnotationPresent(Path.class)) {
				Path path1 = field.getAnnotation(Path.class);
				path = path1.value();
			}

			if (comments.size() > 0) {
				for (String comment : comments) {
					addComment(path, io.github.haswellcore.util.HaswellCoreLang.translateComment(comment));
				}
			}

			if (Modifier.isPrivate(field.getModifiers())) {
				field.setAccessible(true);
			}

			try {
				converter.toConfig(this, field, root, path);
				converter.fromConfig(this, field, root, path);
			} catch (Exception e) {
				if (!skipFailedObjects) {
					throw new InvalidConfigurationException("Could not save the Field", e);
				}
			}
		}
	}

	@Override
	public void save(File file) throws InvalidConfigurationException {
		if (file == null) {
			throw new IllegalArgumentException("File argument can not be null");
		}

		CONFIG_FILE = file;
		save();
	}

	@Override
	public void init() throws InvalidConfigurationException {
		if (!CONFIG_FILE.exists()) {
			if (CONFIG_FILE.getParentFile() != null) {
				CONFIG_FILE.getParentFile().mkdirs();
			}

			try {
				CONFIG_FILE.createNewFile();
				save();
			} catch (IOException e) {
				throw new InvalidConfigurationException("Could not create new empty Config", e);
			}
		} else {
			load();
		}
	}

	@Override
	public void init(File file) throws InvalidConfigurationException {
		if (file == null) {
			throw new IllegalArgumentException("File argument can not be null");
		}

		CONFIG_FILE = file;
		init();
	}

	@Override
	public void reload() throws InvalidConfigurationException {
		load();
	}

	@Override
	public void load() throws InvalidConfigurationException {
		if (CONFIG_FILE == null) {
			throw new IllegalArgumentException("Loading a config without given File");
		}

		loadFromYaml();
		update(root);
		warnUnknownKeys();
		internalLoad(getClass());
	}

	/**
	 * Reports keys in the YAML file that no field maps to. Without this an admin typo such as
	 * 'cauldron.ssetings.dumpMaterials' is silently ignored forever: the field keeps its default
	 * and the file keeps the wrong key. Structural drift around a known key (a value replaced by
	 * a section, or entries below one) is not reported - only keys nothing could ever read.
	 */
	protected void warnUnknownKeys() {
		if (root == null) {
			return;
		}
		HashSet<String> known = new HashSet<String>();
		for (Class<?> clazz = getClass(); !clazz.equals(YamlConfig.class) && clazz.getSuperclass() != null; clazz = clazz.getSuperclass()) {
			for (Field field : clazz.getDeclaredFields()) {
				if (doSkip(field)) {
					continue;
				}
				String path = configPathFor(field);
				known.add(path);
			}
		}
		if (known.isEmpty()) {
			return;
		}
		List<String> leaves = new ArrayList<String>();
		collectLeafPaths(root.getValues(true), "", leaves);
		List<String> unknown = new ArrayList<String>();
		for (String path : leaves) {
			if (known.contains(path)) {
				continue;
			}
			boolean structural = false;
			for (String knownPath : known) {
				if (knownPath.startsWith(path + ".") || path.startsWith(knownPath + ".")) {
					structural = true;
					break;
				}
			}
			if (!structural) {
				unknown.add(path);
			}
		}
		if (!unknown.isEmpty()) {
			Collections.sort(unknown);
			int shown = Math.min(unknown.size(), 10);
			System.out.println("[HaswellCore] Unknown key(s) in " + CONFIG_FILE.getName()
				+ " - no setting maps to them, so they are ignored (check for typos): "
				+ unknown.subList(0, shown)
				+ (unknown.size() > shown ? " ... and " + (unknown.size() - shown) + " more" : ""));
		}
	}

	private void collectLeafPaths(Map<Object, Object> values, String prefix, List<String> out) {
		for (Map.Entry<Object, Object> entry : values.entrySet()) {
			String path = prefix.isEmpty() ? String.valueOf(entry.getKey()) : prefix + "." + entry.getKey();
			Object value = entry.getValue();
			if (value instanceof Map) {
				@SuppressWarnings("unchecked")
				Map<Object, Object> children = (Map<Object, Object>) value;
				collectLeafPaths(children, path, out);
			} else {
				out.add(path);
			}
		}
	}

	private void internalLoad(Class clazz) throws InvalidConfigurationException {
		if (clazz != YamlConfig.class && clazz.getSuperclass() != null
				&& !clazz.getSuperclass().equals(YamlConfig.class)) {
			internalLoad(clazz.getSuperclass());
		}

		boolean save = false;
		for (Field field : clazz.getDeclaredFields()) {
			if (doSkip(field)) {
				continue;
			}

			String path = configPathFor(field);

			if (Modifier.isPrivate(field.getModifiers())) {
				field.setAccessible(true);
			}

			if (root.has(path)) {
				try {
					converter.fromConfig(this, field, root, path);
				} catch (Exception e) {
					throw new InvalidConfigurationException("Could not set field", e);
				}
			} else {
				try {
					converter.toConfig(this, field, root, path);
					converter.fromConfig(this, field, root, path);

					save = true;
				} catch (Exception e) {
					if (!skipFailedObjects) {
						throw new InvalidConfigurationException("Could not get field", e);
					}
				}
			}
		}

		if (save) {
			saveToYaml();
		}
	}

	@Override
	public void load(File file) throws InvalidConfigurationException {
		if (file == null) {
			throw new IllegalArgumentException("File argument can not be null");
		}

		CONFIG_FILE = file;
		load();
	}
}
