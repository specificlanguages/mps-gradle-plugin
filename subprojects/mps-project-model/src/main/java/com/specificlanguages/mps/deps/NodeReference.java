package com.specificlanguages.mps.deps;

/**
 * A reference to a node of an MPS model, identified by the model ID and node ID.
 *
 * @param modelId the ID of the target model (without the model name or a module prefix on regular models)
 * @param nodeId the ID of the target node within the model
 */
public record NodeReference(String modelId, String nodeId) {}
