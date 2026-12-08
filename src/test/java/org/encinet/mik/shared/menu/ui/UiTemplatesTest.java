package org.encinet.mik.shared.menu.ui;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class UiTemplatesTest {
    @Test void toggleLabelsLeadWithACheckboxSoNarrowHostsCannotHideTheState() {
        Component on = UiTemplates.toggleLabel(Component.text("附加功能·监狱", NamedTextColor.YELLOW), true);
        Component off = UiTemplates.toggleLabel(Component.text("附加功能·监狱", NamedTextColor.YELLOW), false);
        assertEquals("[√] 附加功能·监狱", PlainTextComponentSerializer.plainText().serialize(on));
        assertEquals("[  ] 附加功能·监狱", PlainTextComponentSerializer.plainText().serialize(off));
        assertEquals(NamedTextColor.GREEN, on.color());
        assertEquals(NamedTextColor.GRAY, off.color());
        assertEquals(NamedTextColor.YELLOW, on.children().getFirst().color());
        assertEquals(NamedTextColor.YELLOW, off.children().getFirst().color());
    }
}
