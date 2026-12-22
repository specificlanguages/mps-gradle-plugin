package com.specificlanguages.mps.deps;

/** The kind of a module listed in an MPS build project. */
public enum ListedModuleKind {
    LANGUAGE("language"),
    SOLUTION("solution"),
    DEVKIT("devkit");

    private final String jsonValue;

    ListedModuleKind(String jsonValue) {
        this.jsonValue = jsonValue;
    }

    public String jsonValue() {
        return jsonValue;
    }

    public static ListedModuleKind fromJsonValue(String value) {
        for (ListedModuleKind kind : values()) {
            if (kind.jsonValue.equals(value)) {
                return kind;
            }
        }
        throw new ModuleDepsFormatException("Unknown listed module kind '" + value + "'");
    }
}
