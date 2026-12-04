package com.gross.aidreamcommunicator.webmcp.core;

import java.util.ArrayList;
import java.util.List;

/** One user-enterable parameter of an action, derived from its input schema. */
public final class ParamSpec {
    public String name = "";
    /** string | number | integer | boolean | array | object */
    public String type = "string";
    public String description = "";
    public final List<String> enumValues = new ArrayList<>();
    /** Optional display labels parallel to {@link #enumValues}. */
    public final List<String> enumLabels = new ArrayList<>();
    /** Null when the schema declares no default. */
    public String defaultValue;
    public boolean required;

    public boolean hasEnum() {
        return !enumValues.isEmpty();
    }

    public String labelFor(int index) {
        String value = enumValues.get(index);
        if (index < enumLabels.size()) {
            String label = enumLabels.get(index);
            if (label != null && !label.isEmpty() && !label.equals(value)) {
                return label + "  (" + value + ")";
            }
        }
        return value;
    }
}
