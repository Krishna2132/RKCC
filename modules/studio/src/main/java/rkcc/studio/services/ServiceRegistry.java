package rkcc.studio.services;

import rkcc.studio.commands.CommandRegistry;
import rkcc.studio.settings.RecentProjectsStore;
import rkcc.studio.settings.StudioSettings;
import rkcc.studio.ui.theme.ThemeManager;
import rkcc.studio.workspace.WorkspaceService;

import java.util.Objects;

/**
 * Lightweight dependency container wiring non-UI services for RKCC Studio.
 */
public final class ServiceRegistry {

    private final StudioSettings settings;
    private final RecentProjectsStore recentProjectsStore;
    private final WorkspaceService workspaceService;
    private final CommandRegistry commandRegistry;
    private final ThemeManager themeManager;

    public ServiceRegistry(
        StudioSettings settings,
        RecentProjectsStore recentProjectsStore,
        WorkspaceService workspaceService,
        CommandRegistry commandRegistry,
        ThemeManager themeManager
    ) {
        this.settings = Objects.requireNonNull(settings, "settings must not be null");
        this.recentProjectsStore = Objects.requireNonNull(
            recentProjectsStore, "recentProjectsStore must not be null");
        this.workspaceService = Objects.requireNonNull(
            workspaceService, "workspaceService must not be null");
        this.commandRegistry = Objects.requireNonNull(
            commandRegistry, "commandRegistry must not be null");
        this.themeManager = Objects.requireNonNull(themeManager, "themeManager must not be null");
    }

    public static ServiceRegistry createDefault() {
        StudioSettings settings = StudioSettings.defaults();
        RecentProjectsStore recentStore = new RecentProjectsStore(settings.maxRecentEntries());
        WorkspaceService workspaceService = new WorkspaceService(recentStore);
        CommandRegistry commandRegistry = new CommandRegistry();
        ThemeManager themeManager = new ThemeManager();
        return new ServiceRegistry(
            settings,
            recentStore,
            workspaceService,
            commandRegistry,
            themeManager
        );
    }

    public StudioSettings settings() {
        return settings;
    }

    public RecentProjectsStore recentProjectsStore() {
        return recentProjectsStore;
    }

    public WorkspaceService workspaceService() {
        return workspaceService;
    }

    public CommandRegistry commandRegistry() {
        return commandRegistry;
    }

    public ThemeManager themeManager() {
        return themeManager;
    }
}
