package rkcc.studio.services;

import org.junit.jupiter.api.Test;
import rkcc.studio.ui.theme.StudioTheme;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

class ServiceRegistryTest {

    @Test
    void createsDefaultApplicationServices() {
        ServiceRegistry registry = ServiceRegistry.createDefault();

        assertNotNull(registry.settings());
        assertNotNull(registry.recentProjectsStore());
        assertNotNull(registry.workspaceService());
        assertNotNull(registry.commandRegistry());
        assertNotNull(registry.themeManager());
        assertEquals(StudioTheme.MIDNIGHT_VIOLET, registry.themeManager().activeTheme());
    }
}
