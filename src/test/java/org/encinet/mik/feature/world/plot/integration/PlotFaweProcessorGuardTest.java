package org.encinet.mik.feature.world.plot.integration;

import com.sk89q.worldedit.extent.Extent;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

class PlotFaweProcessorGuardTest {
    @Test
    void lateStageReassertOnlySkipsWhenTheGuardIsOutermost() {
        Extent queue = mock(Extent.class);
        PlotFaweProcessor processor = new PlotFaweProcessor(null, UUID.randomUUID(), UUID.randomUUID(), false, false);

        // Anything else wrapped outside the guard hides it, which is what forces the second wrap.
        assertFalse(PlotFaweProcessor.isGuard(queue));
        assertTrue(PlotFaweProcessor.isGuard(processor.construct(queue)));
    }
}
