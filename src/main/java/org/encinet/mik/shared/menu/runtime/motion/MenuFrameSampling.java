package org.encinet.mik.shared.menu.runtime.motion;

import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Predicate;

/** The verified parent can publish while its companion is still waiting for a placement. */
public final class MenuFrameSampling {
    private MenuFrameSampling() { }

    public static <T> boolean publish(List<T> nodes, Predicate<T> companion, Consumer<T> sample,
                               BooleanSupplier attach, Consumer<T> publish) {
        for (T node : nodes) if (!companion.test(node)) sample.accept(node);
        boolean attached = attach.getAsBoolean();
        if (attached) for (T node : nodes) if (companion.test(node)) sample.accept(node);
        for (T node : nodes) if (attached || !companion.test(node)) publish.accept(node);
        return attached;
    }
}
