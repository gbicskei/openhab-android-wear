package org.openhab.habdroid.wear.tile

import org.junit.Assert.assertEquals
import org.junit.Test
import org.openhab.habdroid.wear.data.model.CommandDescription
import org.openhab.habdroid.wear.data.model.CommandOption
import org.openhab.habdroid.wear.data.model.Item
import org.openhab.habdroid.wear.data.model.StateDescription
import org.openhab.habdroid.wear.data.model.TileItem
import org.openhab.habdroid.wear.data.model.WearComplicationConfig

class TapRoutingTest {

    private fun item(
        type: String = "Switch",
        state: String = "OFF",
        groupType: String? = null,
        stateDescription: StateDescription? = null,
        options: List<String> = emptyList()
    ) = Item(
        name = "I",
        type = type,
        state = state,
        groupType = groupType,
        stateDescription = stateDescription,
        commandDescription = if (options.isEmpty()) null
        else CommandDescription(options.map { CommandOption(command = it) })
    )

    private fun tile(
        item: Item = item(),
        action: String? = null,
        commandValue: String? = null,
        needsConfirmation: Boolean = false,
        doubleTapItem: String? = null,
        complementAction: Boolean = false,
        valueItem: Item? = null
    ) = TileItem(
        item = item, action = action, commandValue = commandValue,
        needsConfirmation = needsConfirmation, doubleTapItem = doubleTapItem,
        complementAction = complementAction, valueItem = valueItem
    )

    private fun route(t: TileItem) = routeTileTap(t)

    // ---- Tile table ----

    // Liveness is no longer an input: command and toggle slots are always clickable (H28)
    @Test fun tile0_commandAlwaysClickable() =
        assertEquals(TapTarget.Command("OPEN", false), route(tile(action = "command", commandValue = "OPEN")))

    @Test fun tile0_toggleAlwaysClickable() =
        assertEquals(TapTarget.Toggle(false), route(tile()))

    @Test fun tile1_navigate() =
        assertEquals(TapTarget.Navigate("x", false), route(tile(action = "page:x")))

    @Test fun tile1_navigateConfirm() =
        assertEquals(TapTarget.Navigate("x", true), route(tile(action = "page:x", needsConfirmation = true)))

    @Test fun tile2_contactIsDisplayOnly() =
        assertEquals(TapTarget.None, route(tile(item = item(type = "Contact", state = "OPEN"))))

    @Test fun tile3_doubleTapItem() =
        assertEquals(TapTarget.QuickAction, route(tile(doubleTapItem = "Other")))

    @Test fun tile3_validComplement() =
        assertEquals(
            TapTarget.QuickAction,
            route(tile(item = item(type = "Dimmer"), complementAction = true))
        )

    @Test fun tile3_invalidComplementIgnored() =
        assertEquals(TapTarget.Toggle(false), route(tile(complementAction = true)))

    @Test fun tile4_dimmerIsRotary() =
        assertEquals(TapTarget.Rotary, route(tile(item = item(type = "Dimmer"))))

    @Test fun tile4_numberWithMinMaxIsRotary() =
        assertEquals(
            TapTarget.Rotary,
            route(tile(item = item(type = "Number", stateDescription = StateDescription(minimum = 0.0, maximum = 10.0))))
        )

    @Test fun tile4_readOnlyMinMaxNotRange() =
        assertEquals(
            TapTarget.Toggle(false),
            route(
                tile(
                    item = item(
                        type = "Number",
                        stateDescription = StateDescription(minimum = 0.0, maximum = 10.0, isReadOnly = true)
                    )
                )
            )
        )

    @Test fun tile4_toggleBypassesRange() =
        assertEquals(TapTarget.Toggle(false), route(tile(item = item(type = "Dimmer"), action = "toggle")))

    @Test fun tile5_color() =
        assertEquals(TapTarget.ColorPicker, route(tile(item = item(type = "Color"))))

    @Test fun tile5_toggleDoesNotOverrideColor() =
        assertEquals(TapTarget.ColorPicker, route(tile(item = item(type = "Color"), action = "toggle")))

    @Test fun tile5_commandDoesNotOverrideColor() =
        assertEquals(
            TapTarget.ColorPicker,
            route(tile(item = item(type = "Color"), action = "command", commandValue = "ON"))
        )

    @Test fun tile6_rollershutter() =
        assertEquals(TapTarget.RollerShutter, route(tile(item = item(type = "Rollershutter"))))

    @Test fun tile6_toggleDoesNotOverrideRollershutter() =
        assertEquals(TapTarget.RollerShutter, route(tile(item = item(type = "Rollershutter"), action = "toggle")))

    @Test fun tile7_commandOptions() =
        assertEquals(TapTarget.ChoicePicker, route(tile(item = item(type = "String", options = listOf("A", "B")))))

    @Test fun tile7_toggleBypassesCommandOptions() =
        assertEquals(
            TapTarget.Toggle(false),
            route(tile(item = item(type = "Switch", options = listOf("ON", "OFF")), action = "toggle"))
        )

    @Test fun tile7_commandDoesNotOverrideCommandOptions() =
        assertEquals(
            TapTarget.ChoicePicker,
            route(tile(item = item(type = "String", options = listOf("A")), action = "command", commandValue = "A"))
        )

    @Test fun tile8_confirmationActiveBakesOff() =
        assertEquals(TapTarget.Command("OFF", true), route(tile(item = item(state = "ON"), needsConfirmation = true)))

    @Test fun tile8_confirmationInactiveBakesOn() =
        assertEquals(TapTarget.Command("ON", true), route(tile(item = item(state = "OFF"), needsConfirmation = true)))

    @Test fun tile8_confirmationUsesDisplayItemState() =
        assertEquals(
            TapTarget.Command("OFF", true),
            route(tile(item = item(state = "OFF"), valueItem = item(state = "ON"), needsConfirmation = true))
        )

    @Test fun tile8_confirmationFixedCommand() =
        assertEquals(
            TapTarget.Command("PLAY", true),
            route(tile(action = "command", commandValue = "PLAY", needsConfirmation = true))
        )

    @Test fun tile9_fixedCommand() =
        assertEquals(TapTarget.Command("PLAY", false), route(tile(action = "command", commandValue = "PLAY")))

    @Test fun tile9_commandWithoutValueToggles() =
        assertEquals(TapTarget.Toggle(false), route(tile(action = "command")))

    @Test fun tile10_defaultToggle() =
        assertEquals(TapTarget.Toggle(false), route(tile()))

    // ---- Quick action primary ----

    private fun primary(
        action: String? = null,
        cmd: String? = null,
        confirm: Boolean = false,
        toggleable: Boolean = true,
        range: Boolean = false,
        complement: Boolean = false
    ) = routeQuickActionPrimary(action, cmd, confirm, toggleable, range, complement)

    @Test fun primary_toggle() = assertEquals(TapTarget.Toggle(false), primary(action = "toggle", toggleable = false))
    @Test fun primary_autoToggleable() = assertEquals(TapTarget.Toggle(false), primary())
    @Test fun primary_command() = assertEquals(TapTarget.Command("X", false), primary(action = "command", cmd = "X"))
    @Test fun primary_autoOther() = assertEquals(TapTarget.AutoControl, primary(toggleable = false))
    @Test fun primary_commandWithoutValueToggles() = assertEquals(TapTarget.Toggle(false), primary(action = "command"))
    @Test fun primary_confirmToggle() = assertEquals(TapTarget.Toggle(true), primary(action = "toggle", confirm = true))
    @Test fun primary_confirmCommand() =
        assertEquals(TapTarget.Command("X", true), primary(action = "command", cmd = "X", confirm = true))
    @Test fun primary_confirmAutoToggleable() = assertEquals(TapTarget.Toggle(true), primary(confirm = true))
    @Test fun primary_confirmAutoRangeOpensControl() =
        assertEquals(TapTarget.AutoControl, primary(confirm = true, range = true))
    @Test fun primary_confirmAutoOtherOpensControl() =
        assertEquals(TapTarget.AutoControl, primary(confirm = true, toggleable = false))

    // Complement slot (H09): auto primary opens the control, toggle primary still toggles
    @Test fun primary_complementAutoDimmerOpensControl() =
        assertEquals(TapTarget.AutoControl, primary(range = true, complement = true))
    @Test fun primary_complementAutoColorShutterOpensControl() =
        assertEquals(TapTarget.AutoControl, primary(range = false, complement = true))
    @Test fun primary_complementAutoConfirmOpensControl() =
        assertEquals(TapTarget.AutoControl, primary(confirm = true, complement = true))
    @Test fun primary_complementToggleStillToggles() =
        assertEquals(TapTarget.Toggle(false), primary(action = "toggle", complement = true))
    @Test fun primary_noComplementAutoToggleableStillToggles() =
        assertEquals(TapTarget.Toggle(false), primary(range = false, complement = false))
    // Complement secondary: auto primary -> double tap toggles; toggle primary -> double tap opens control
    @Test fun complement_autoPrimaryDoubleTapToggles() =
        assertEquals(TapTarget.Toggle(false), routeQuickActionSecondary(
            tile(item = item(type = "Dimmer"), complementAction = true).complementDoubleTapAction ?: "auto", null, false))
    @Test fun complement_togglePrimaryDoubleTapOpensControl() =
        assertEquals(TapTarget.AutoControl, routeQuickActionSecondary(
            tile(item = item(type = "Dimmer"), action = "toggle", complementAction = true).complementDoubleTapAction ?: "auto", null, false))

    // ---- Quick action secondary ----

    @Test fun secondary_toggle() = assertEquals(TapTarget.Toggle(false), routeQuickActionSecondary("toggle", null, false))
    @Test fun secondary_command() = assertEquals(TapTarget.Command("X", false), routeQuickActionSecondary("command", "X", false))
    @Test fun secondary_commandWithoutValueToggles() =
        assertEquals(TapTarget.Toggle(false), routeQuickActionSecondary("command", null, false))
    @Test fun secondary_autoString() = assertEquals(TapTarget.AutoControl, routeQuickActionSecondary("auto", null, false))
    @Test fun secondary_null() = assertEquals(TapTarget.AutoControl, routeQuickActionSecondary(null, null, false))
    @Test fun secondary_confirmToggle() = assertEquals(TapTarget.Toggle(true), routeQuickActionSecondary("toggle", null, true))
    @Test fun secondary_confirmCommand() =
        assertEquals(TapTarget.Command("X", true), routeQuickActionSecondary("command", "X", true))
    @Test fun secondary_confirmAuto() = assertEquals(TapTarget.AutoControl, routeQuickActionSecondary("auto", null, true))

    // ---- Auto control ----

    @Test fun auto_cachedFallbackToggles() =
        assertEquals(TapTarget.Toggle(false), routeAutoControl(item(type = "String"), requireToggleable = false))
    @Test fun auto_fetchedNonToggleableRotary() =
        assertEquals(TapTarget.Rotary, routeAutoControl(item(type = "String"), requireToggleable = true))
    @Test fun auto_fetchedSwitchToggles() =
        assertEquals(TapTarget.Toggle(false), routeAutoControl(item(type = "Switch"), requireToggleable = true))
    @Test fun auto_color() = assertEquals(TapTarget.ColorPicker, routeAutoControl(item(type = "Color"), false))
    @Test fun auto_dimmer() = assertEquals(TapTarget.Rotary, routeAutoControl(item(type = "Dimmer"), false))

    // ---- Complication table ----

    private fun comp(i: Item, readOnly: Boolean = false) =
        routeComplicationTap(i, WearComplicationConfig(item = "I", readOnly = readOnly))

    @Test fun comp_switch() = assertEquals(TapTarget.ToggleControl, comp(item(type = "Switch")))
    @Test fun comp_group() = assertEquals(TapTarget.ToggleControl, comp(item(type = "Group")))
    @Test fun comp_dimmer() = assertEquals(TapTarget.Rotary, comp(item(type = "Dimmer")))
    @Test fun comp_numberRange() =
        assertEquals(TapTarget.Rotary, comp(item(type = "Number", stateDescription = StateDescription(minimum = 0.0, maximum = 5.0))))
    @Test fun comp_color() = assertEquals(TapTarget.ColorPicker, comp(item(type = "Color")))
    @Test fun comp_rollershutter() = assertEquals(TapTarget.RollerShutter, comp(item(type = "Rollershutter")))
    @Test fun comp_commandOptions() = assertEquals(TapTarget.ChoicePicker, comp(item(type = "String", options = listOf("A"))))
    @Test fun comp_other() = assertEquals(TapTarget.Detail, comp(item(type = "String")))
    @Test fun comp_readOnlyConfigShowsDetail() = assertEquals(TapTarget.Detail, comp(item(type = "Color"), readOnly = true))
    @Test fun comp_nullConfig() = assertEquals(TapTarget.ToggleControl, routeComplicationTap(item(type = "Switch"), null))

    // ---- Toggle command ----

    @Test fun toggle_onToOff() = assertEquals("OFF", toggleCommand("Switch", "ON"))
    @Test fun toggle_offToOn() = assertEquals("ON", toggleCommand("Switch", "OFF"))
    @Test fun toggle_numericPositiveToOff() = assertEquals("OFF", toggleCommand("Dimmer", "30"))
    @Test fun toggle_zeroToOn() = assertEquals("ON", toggleCommand("Dimmer", "0"))
    @Test fun toggle_nullStateToOn() = assertEquals("ON", toggleCommand(null, null))
    @Test fun toggle_shutterAt50Up() = assertEquals("UP", toggleCommand("Rollershutter", "50"))
    @Test fun toggle_shutterBelow50Down() = assertEquals("DOWN", toggleCommand("Rollershutter", "49"))
    @Test fun toggle_shutterNullDown() = assertEquals("DOWN", toggleCommand("Rollershutter", null))
    // ---- Icon resource IDs ----
    @Test fun resId_regular() = assertEquals("icon_main_3", iconResourceId(TileItem(item = item(), page = "main", slot = 3)))
    @Test fun resId_nav() =
        assertEquals("icon_nav_main_2", iconResourceId(TileItem(item = item(), page = "main", slot = 2, action = "page:lights")))
    @Test fun resId_twoNavSlotsSameTargetDistinct() {
        val a = iconResourceId(TileItem(item = item(), page = "main", slot = 1, action = "page:lights"))
        val b = iconResourceId(TileItem(item = item(), page = "main", slot = 2, action = "page:lights"))
        assert(a != b)
    }

    // ---- R01 F16: gaps ----
    @Test fun tile4_groupDimmerIsRotary() =
        assertEquals(TapTarget.Rotary, route(tile(item = item(type = "Group", groupType = "Dimmer", state = "40"))))
    @Test fun tile7_commandOptionsBeatConfirmation() =
        assertEquals(
            TapTarget.ChoicePicker,
            route(tile(item = item(type = "String", options = listOf("A")), needsConfirmation = true))
        )
    @Test fun primary_confirmCommandWithoutValueToggles() =
        assertEquals(TapTarget.Toggle(true), primary(action = "command", cmd = null, confirm = true))
    @Test fun comp_contactShowsDetail() =
        assertEquals(TapTarget.Detail, comp(item(type = "Contact", state = "OPEN")))
    @Test fun comp_readOnlyMinMaxShowsDetail() =
        assertEquals(
            TapTarget.Detail,
            comp(item(type = "Number", stateDescription = StateDescription(minimum = 0.0, maximum = 10.0, isReadOnly = true)))
        )
    @Test fun complement_colorAndShutterRouteThroughQuickAction() {
        assertEquals(TapTarget.QuickAction, route(tile(item = item(type = "Color"), complementAction = true)))
        assertEquals(TapTarget.QuickAction, route(tile(item = item(type = "Rollershutter"), complementAction = true)))
    }
    @Test fun complement_validOnlyForDimmerColorShutter() {
        for (type in listOf("Dimmer", "Color", "Rollershutter")) {
            val t = tile(item = item(type = type), complementAction = true)
            assertEquals(type, true, t.hasComplementAction)
            assertEquals(type, "toggle", t.complementDoubleTapAction)
        }
        for (type in listOf("Switch", "String", "Number")) {
            assertEquals(type, false, tile(item = item(type = type), complementAction = true).hasComplementAction)
        }
        // A doubleTapItem disables the complement
        assertEquals(false, tile(item = item(type = "Color"), complementAction = true, doubleTapItem = "X").hasComplementAction)
    }
    @Test fun complement_singleTapOpensTheTypeControl() {
        // routeQuickActionPrimary -> AutoControl, resolved in tile order
        assertEquals(TapTarget.ColorPicker, routeAutoControl(item(type = "Color"), false, tileOrder = true))
        assertEquals(TapTarget.RollerShutter, routeAutoControl(item(type = "Rollershutter"), false, tileOrder = true))
        assertEquals(TapTarget.Rotary, routeAutoControl(item(type = "Dimmer"), false, tileOrder = true))
    }

    // ---- R01 F14: complement + Auto resolves in tile order ----
    @Test fun complement_dimmerWithOptionsOpensRotaryLikeTile() {
        val dimmer = item(type = "Dimmer", state = "40", options = listOf("0", "50", "100"))
        // Tile without double tap opens the rotary control ...
        assertEquals(TapTarget.Rotary, route(tile(item = dimmer)))
        // ... and so does the complement slot's single tap
        assertEquals(TapTarget.Rotary, routeAutoControl(dimmer, requireToggleable = false, tileOrder = true))
    }
    @Test fun auto_defaultOrderUnchangedForDoubleTapItems() =
        assertEquals(
            TapTarget.ChoicePicker,
            routeAutoControl(item(type = "Dimmer", options = listOf("0", "100")), requireToggleable = false)
        )
}
