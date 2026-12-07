/**
 * The types that the plugin and the make worker exchange. The worker code is loaded in a class loader of its own, which
 * takes the classes of this package from the plugin's class loader, so both sides use the same classes. These types may
 * only refer to JDK classes and to each other.
 */
@NullMarked
package com.specificlanguages.mps.internal.worker.protocol;

import org.jspecify.annotations.NullMarked;
