package com.specificlanguages.mps.modelparser;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;

/** The nodes of an MPS model. */
public final class ParsedModel {
    private final String modelId;
    private final List<ModelNode> roots;
    private volatile @Nullable Map<String, ModelNode> nodesById;

    public ParsedModel(String modelId, List<ModelNode> roots) {
        this.modelId = Objects.requireNonNull(modelId, "modelId");
        this.roots = List.copyOf(roots);
    }

    /** The model ID from the {@code ref} attribute of {@code <model>}, without the model name or module prefix. */
    public String modelId() {
        return modelId;
    }

    /** The root nodes, in model order. */
    public List<ModelNode> roots() {
        return roots;
    }

    /** The node with the given id, or null if the model has none. */
    public @Nullable ModelNode node(String id) {
        Map<String, ModelNode> byId = nodesById;
        if (byId == null) {
            byId = roots.stream()
                    .flatMap(root -> Stream.concat(Stream.of(root), root.descendants()))
                    .collect(Collectors.toUnmodifiableMap(
                            ModelNode::id, Function.identity(), (first, second) -> first));
            nodesById = byId;
        }
        return byId.get(id);
    }
}
