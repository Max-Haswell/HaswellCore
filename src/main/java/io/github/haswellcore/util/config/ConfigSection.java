package io.github.haswellcore.util.config;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * @author geNAZt (fabian.fassbender42@googlemail.com)
 */
public class ConfigSection {
    private String fullPath;
    protected final Map<Object, Object> map = new LinkedHashMap<>();

    public ConfigSection() {
        this.fullPath = "";
    }

    public ConfigSection(ConfigSection root, String key) {
        this.fullPath = (!root.fullPath.equals("")) ? root.fullPath + "." + key : key;
    }

    public ConfigSection create(String path) {
        if (path == null) {
            throw new IllegalArgumentException("Cannot create section at empty path");
        }

        String[] nodes = path.split("\\.", -1);
        ConfigSection section = this;
        StringBuilder traversed = new StringBuilder();
        for (int i = 0; i < nodes.length; i++) {
            String node = nodes[i];
            if (i > 0) {
                traversed.append('.');
            }
            traversed.append(node);

            Object existing = section.map.get(node);
            if (existing instanceof ConfigSection) {
                section = (ConfigSection) existing;
            } else if (section.map.containsKey(node)) {
                throw pathConflict(path, traversed.toString());
            } else {
                ConfigSection child = new ConfigSection(section, node);
                section.map.put(node, child);
                section = child;
            }
        }
        return section;
    }

    private IllegalArgumentException pathConflict(String path, String conflictingPath) {
        return new IllegalArgumentException("Cannot use path '" + path + "': '" + conflictingPath
            + "' conflicts with a non-section value");
    }

    public void set(String path, Object value) {
        set(path, value, true);
    }

    public void set(String path, Object value, boolean searchForSubNodes) {
        if (path == null) {
            throw new IllegalArgumentException("Cannot set a value at empty path");
        }

        ConfigSection section = this;
        String key = path;
        if (searchForSubNodes) {
            String[] nodes = path.split("\\.", -1);
            StringBuilder traversed = new StringBuilder();
            for (int i = 0; i < nodes.length - 1; i++) {
                String node = nodes[i];
                if (i > 0) {
                    traversed.append('.');
                }
                traversed.append(node);

                Object existing = section.map.get(node);
                if (existing instanceof ConfigSection) {
                    section = (ConfigSection) existing;
                } else if (section.map.containsKey(node)) {
                    throw pathConflict(path, traversed.toString());
                } else if (value == null) {
                    // Removing a missing deep path must not create empty parent sections.
                    return;
                } else {
                    ConfigSection child = new ConfigSection(section, node);
                    section.map.put(node, child);
                    section = child;
                }
            }
            key = nodes[nodes.length - 1];
        }

        Object existing = section.map.get(key);
        if (value == null) {
            section.map.remove(key);
            return;
        }
        if (section.map.containsKey(key) && (existing instanceof ConfigSection) != (value instanceof ConfigSection)) {
            throw pathConflict(path, path);
        }
        if (existing instanceof ConfigSection && existing != value) {
            throw new IllegalArgumentException("Cannot replace section at path '" + path
                + "'; update its child paths or remove it first");
        }
        section.map.put(key, value);
    }

    protected void mapChildrenValues(Map<Object, Object> output, ConfigSection section, boolean deep) {
        if (section != null) {
            for (Map.Entry<Object, Object> entry : section.map.entrySet()) {
                if (entry.getValue() instanceof ConfigSection) {
                    Map<Object, Object> result = new LinkedHashMap<>();

                    output.put(entry.getKey(), result);

                    if (deep) {
                        mapChildrenValues(result, (ConfigSection) entry.getValue(), true);
                    }
                } else {
                    output.put(entry.getKey(), entry.getValue());
                }
            }
        }
    }

    public Map<Object, Object> getValues(boolean deep) {
        Map<Object, Object> result = new LinkedHashMap<>();
        mapChildrenValues(result, this, deep);
        return result;
    }

    public void remove(String path) {
        this.set(path, null);
    }

    public boolean has(String path) {
        if (path == null) {
            throw new IllegalArgumentException("Cannot remove a Value at empty path");
        }

        String[] nodes = path.split("\\.", -1);
        ConfigSection section = this;
        for (int i = 0; i < nodes.length - 1; i++) {
            Object child = section.map.get(nodes[i]);
            if (!(child instanceof ConfigSection)) {
                return false;
            }
            section = (ConfigSection) child;
        }
        return section.map.containsKey(nodes[nodes.length - 1]);
    }

    public <T> T get(String path) {
        if (path == null) {
            throw new IllegalArgumentException("Cannot get a value at empty path");
        }

        String[] nodes = path.split("\\.", -1);
        ConfigSection section = this;
        for (int i = 0; i < nodes.length - 1; i++) {
            Object child = section.map.get(nodes[i]);
            if (!(child instanceof ConfigSection)) {
                return null;
            }
            section = (ConfigSection) child;
        }
        return (T) section.map.get(nodes[nodes.length - 1]);
    }

    public Map getRawMap() {
        return map;
    }

    /** Converts nested maps into sections recursively so dotted paths can be traversed on load. */
    public static ConfigSection convertFromMap(Map config) {
        ConfigSection configSection = new ConfigSection();
        for (Object entryObject : config.entrySet()) {
            Map.Entry entry = (Map.Entry) entryObject;
            Object value = entry.getValue();
            if (value instanceof Map) {
                value = convertFromMap((Map) value);
            }
            configSection.map.put(entry.getKey(), value);
        }

        return configSection;
    }
}
