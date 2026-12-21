package com.gracefultools.astrid.ui.sidebar

/**
 * The sidebar sections a reader can hide (core CONTRACTS.md D79, web ADEV-885, Android ADEV-891):
 * the two public ones. [key] is D79's own name for each, so the stored flag is
 * `astrid.sidebarSectionHidden.<key>` on every client.
 */
enum class SidebarSection(val key: String) {
    PUBLIC_SHARED_LISTS("publicSharedLists"),
    PUBLIC_LISTS("publicLists"),
}

/**
 * Where a hidden section is remembered (D79 §5): per device, never synced, one flag per section,
 * and only "hidden" is stored. [com.gracefultools.astrid.Preferences] keeps it; [InMemory] is for
 * a sidebar that has no device to remember on.
 */
interface SidebarSectionStore {
    fun isSidebarSectionHidden(section: SidebarSection): Boolean
    fun setSidebarSectionHidden(section: SidebarSection, hidden: Boolean)

    class InMemory : SidebarSectionStore {
        private val hidden = mutableSetOf<SidebarSection>()
        override fun isSidebarSectionHidden(section: SidebarSection) = section in hidden
        override fun setSidebarSectionHidden(section: SidebarSection, hidden: Boolean) {
            if (hidden) this.hidden += section else this.hidden -= section
        }
    }
}
