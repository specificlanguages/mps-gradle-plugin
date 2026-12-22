package com.specificlanguages.mps.deps;

import java.util.Objects;

/**
 * A reference to a node of an MPS model, identified by the model ID and node ID.
 *
 * @param modelId the ID of the target model (without the model name or a module prefix on regular models)
 * @param nodeId the ID of the target node within the model
 */
public record NodeReference(String modelId, String nodeId) implements Comparable<NodeReference> {
    public NodeReference {
        Objects.requireNonNull(modelId, "modelId");
        Objects.requireNonNull(nodeId, "nodeId");
    }

    /** Parses a reference serialized as {@code modelId/nodeId}. */
    public static NodeReference parse(String value) {
        Objects.requireNonNull(value, "value");
        int slash = value.lastIndexOf('/');
        if (slash <= 0 || slash == value.length() - 1) {
            throw new ModuleDepsFormatException("Invalid node reference '" + value + "': expected '<modelId>/<nodeId>'");
        }
        return new NodeReference(value.substring(0, slash), value.substring(slash + 1));
    }

    /** Serializes as {@code modelId/nodeId}. */
    public String format() {
        return modelId + "/" + nodeId;
    }

    @Override
    public int compareTo(NodeReference other) {
        int cmp = modelId.compareTo(other.modelId);
        return cmp != 0 ? cmp : nodeId.compareTo(other.nodeId);
    }
}
