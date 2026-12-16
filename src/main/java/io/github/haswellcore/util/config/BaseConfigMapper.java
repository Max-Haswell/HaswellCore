package io.github.haswellcore.util.config;

import org.yaml.snakeyaml.DumperOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.CustomClassLoaderConstructor;
import org.yaml.snakeyaml.error.YAMLException;
import org.yaml.snakeyaml.representer.Representer;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.lang.reflect.Field;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.PosixFilePermission;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * @author geNAZt (fabian.fassbender42@googlemail.com)
 */
public class BaseConfigMapper extends BaseConfig {
	private transient Yaml yaml;
	protected transient ConfigSection root;
	private transient Map<String, ArrayList<String>> comments = new LinkedHashMap<>();
	private transient Representer yamlRepresenter = new Representer();

	protected BaseConfigMapper() {
		DumperOptions yamlOptions = new DumperOptions();
		yamlOptions.setIndent(2);
		yamlOptions.setDefaultFlowStyle(DumperOptions.FlowStyle.BLOCK);

		yamlRepresenter.setDefaultFlowStyle(DumperOptions.FlowStyle.BLOCK);

		yaml = new Yaml(new CustomClassLoaderConstructor(BaseConfigMapper.class.getClassLoader()), yamlRepresenter, yamlOptions);

        /*
        Configure the settings for serializing via the annotations present.
         */
		configureFromSerializeOptionsAnnotation();
	}

	protected void loadFromYaml() throws InvalidConfigurationException {
		root = new ConfigSection();

		try (InputStreamReader fileReader = new InputStreamReader(new FileInputStream(CONFIG_FILE), Charset.forName("UTF-8"))) {
			Object object = yaml.load(fileReader);

			if (object != null) {
				convertMapsToSections((Map<?, ?>) object, root);
			}
		} catch (IOException | ClassCastException | YAMLException e) {
			throw new InvalidConfigurationException("Could not load YML", e);
		}
	}

	private void convertMapsToSections(Map<?, ?> input, ConfigSection section) {
		convertMapsToSections(input, section, "");
	}

	private void convertMapsToSections(Map<?, ?> input, ConfigSection section, String parentPath) {
		if (input == null) {
			return;
		}

		for (Map.Entry<?, ?> entry : input.entrySet()) {
			String key = entry.getKey().toString();
			Object value = entry.getValue();
			String path = parentPath.length() == 0 ? key : parentPath + "." + key;

			if (value instanceof Map && !isMapFieldPath(path)) {
				convertMapsToSections((Map<?, ?>) value, section.create(key), path);
			} else {
				// Keep Map-typed config fields as ordinary maps. ConfigSection.create splits dots in
				// path names, but these maps contain dynamic keys (world/plugin names) where a dot is
				// data, not a section separator. The Map converter handles these raw nested maps.
				section.set(key, value, false);
			}
		}
	}

	private boolean isMapFieldPath(String configPath) {
		for (Class<?> clazz = getClass(); clazz != null && !clazz.equals(YamlConfig.class);
		     clazz = clazz.getSuperclass()) {
			for (Field field : clazz.getDeclaredFields()) {
				if (!Map.class.isAssignableFrom(field.getType())) {
					continue;
				}
				String path = configPathFor(field);
				if (configPath.equals(path)) {
					return true;
				}
			}
		}
		return false;
	}

	protected void saveToYaml() throws InvalidConfigurationException {
		try {
			StringBuilder writeLines = new StringBuilder();
			if (CONFIG_HEADER != null) {
				for (String line : CONFIG_HEADER) {
					writeLines.append("# ").append(line).append("\n");
				}

				writeLines.append("\n");
			}

			Integer depth = 0;
			ArrayList<String> keyChain = new ArrayList<>();
			String yamlString = yaml.dump(root.getValues(true));
			for (String line : yamlString.split("\n")) {
				if (line.startsWith(new String(new char[depth]).replace("\0", " "))) {
					keyChain.add(line.split(":")[0].trim());
					depth = depth + 2;
				} else {
					if (line.startsWith(new String(new char[depth - 2]).replace("\0", " "))) {
						keyChain.remove(keyChain.size() - 1);
					} else {
						//Check how much spaces are infront of the line
						int spaces = 0;
						for (int i = 0; i < line.length(); i++) {
							if (line.charAt(i) == ' ') {
								spaces++;
							} else {
								break;
							}
						}

						depth = spaces;

						if (spaces == 0) {
							keyChain = new ArrayList<>();
							depth = 2;
						} else {
							ArrayList<String> temp = new ArrayList<>();
							int index = 0;
							for (int i = 0; i < spaces; i = i + 2, index++) {
								temp.add(keyChain.get(index));
							}

							keyChain = temp;

							depth = depth + 2;
						}
					}

					keyChain.add(line.split(":")[0].trim());
				}

				String search;
				if (keyChain.size() > 0) {
					search = join(keyChain, ".");
				} else {
					search = "";
				}

				if (comments.containsKey(search)) {
					for (String comment : comments.get(search)) {
						writeLines.append(new String(new char[depth - 2]).replace("\0", " "));
						writeLines.append("# ");
						writeLines.append(comment);
						writeLines.append("\n");
					}
				}

				writeLines.append(line).append("\n");
			}

			writeAtomically(CONFIG_FILE, writeLines.toString());
		} catch (IOException e) {
			throw new InvalidConfigurationException("Could not save YML", e);
		}
	}

	static void writeAtomically(File target, String content) throws IOException {
		Path destination = resolveSymbolicLinkTarget(target.toPath());
		Path parent = destination.getParent();
		if (parent == null) {
			throw new IOException("Config file has no parent directory: " + target);
		}
		Files.createDirectories(parent);
		String fileName = destination.getFileName() == null ? "config" : destination.getFileName().toString();
		Path temporary = Files.createTempFile(parent, "." + fileName + "-", ".tmp");
		boolean moved = false;
		try {
			java.util.Set<PosixFilePermission> permissions = null;
			if (Files.exists(destination)) {
				try {
					permissions = Files.getPosixFilePermissions(destination);
				} catch (IOException | UnsupportedOperationException ignored) {
					// POSIX permissions are not available on every filesystem.
				}
			}
			try (java.io.BufferedWriter writer = Files.newBufferedWriter(temporary, StandardCharsets.UTF_8)) {
				writer.write(content);
			}
			if (permissions != null) {
				try {
					Files.setPosixFilePermissions(temporary, permissions);
				} catch (IOException | UnsupportedOperationException ignored) {
					// Keep the staged file's defaults if the filesystem cannot copy the old mode.
				}
			}
			try {
				Files.move(temporary, destination, StandardCopyOption.REPLACE_EXISTING,
						StandardCopyOption.ATOMIC_MOVE);
			} catch (AtomicMoveNotSupportedException | FileAlreadyExistsException unsupported) {
				Files.move(temporary, destination, StandardCopyOption.REPLACE_EXISTING);
			}
			moved = true;
		} finally {
			if (!moved) {
				Files.deleteIfExists(temporary);
			}
		}
	}

	private static Path resolveSymbolicLinkTarget(Path path) throws IOException {
		Path destination = path.toAbsolutePath().normalize();
		java.util.Set<Path> visited = new java.util.HashSet<Path>();
		while (Files.isSymbolicLink(destination)) {
			if (!visited.add(destination)) {
				throw new IOException("Symbolic link loop in config path: " + destination);
			}
			Path link = Files.readSymbolicLink(destination);
			destination = link.isAbsolute() ? link : destination.getParent().resolve(link);
			destination = destination.toAbsolutePath().normalize();
		}
		return destination;
	}

	private static String join(List<String> list, String conjunction) {
		StringBuilder sb = new StringBuilder();
		boolean first = true;
		for (String item : list) {
			if (first) {
				first = false;
			} else {
				sb.append(conjunction);
			}
			sb.append(item);
		}

		return sb.toString();
	}

	public void addComment(String key, String value) {
		if (!comments.containsKey(key)) {
			comments.put(key, new ArrayList<String>());
		}

		comments.get(key).add(value);
	}

	public void clearComments() {
		comments.clear();
	}
}
