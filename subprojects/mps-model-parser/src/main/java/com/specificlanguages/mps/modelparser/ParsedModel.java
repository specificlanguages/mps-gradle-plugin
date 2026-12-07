package com.specificlanguages.mps.modelparser;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;

/** The nodes of an MPS model. */
public final class ParsedModel {
    private final List<ModelNode> roots;
    private volatile @Nullable Map<String, ModelNode> nodesById;

    public ParsedModel(List<ModelNode> roots) {
        this.roots = List.copyOf(roots);
    }

    /** The root nodes, in model order. */
    public List<ModelNode> roots() {
        return roots;
    }

    /** The node with the given id. */
    public Optional<ModelNode> node(String id) {
        Map<String, ModelNode> byId = nodesById;
        if (byId == null) {
            byId = roots.stream()
                    .flatMap(root -> Stream.concat(Stream.of(root), root.descendants()))
                    .collect(Collectors.toUnmodifiableMap(
                            ModelNode::id, Function.identity(), (first, second) -> first));
            nodesById = byId;
        }
        return Optional.ofNullable(byId.get(id));
    }
}
