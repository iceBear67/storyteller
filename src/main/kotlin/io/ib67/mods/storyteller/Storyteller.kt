package io.ib67.mods.storyteller

import io.ib67.mods.storyteller.commands.ActionCommands
import io.ib67.mods.storyteller.commands.CustomItemArgument
import io.ib67.mods.storyteller.commands.DialogRefArgument
import io.ib67.mods.storyteller.commands.GiveItemCommand
import io.ib67.mods.storyteller.commands.ScriptCommands
import io.ib67.mods.storyteller.commands.ScriptFunctionArgument
import io.ib67.mods.storyteller.commands.ScriptRunCommand
import io.ib67.mods.storyteller.commands.StateSelectorOptions
import io.ib67.mods.storyteller.commands.StorytellerCommands
import io.ib67.mods.storyteller.dialog.CommandTokenRegistry
import io.ib67.mods.storyteller.dialog.DialogScriptRegistry
import io.ib67.mods.storyteller.dialog.runner.CommandExecutor
import io.ib67.mods.storyteller.dialog.runner.DebugActionRenderer
import io.ib67.mods.storyteller.dialog.runner.NpcDialogueTextRenderer
import io.ib67.mods.storyteller.dialog.runner.ScriptConditionEvaluator
import io.ib67.mods.storyteller.dialog.session.ActionTickContext
import io.ib67.mods.storyteller.event.FabricEvents
import io.ib67.kiwi.event.HierarchyEventBus
import io.ib67.kiwi.event.api.EventBus
import io.ib67.mods.storyteller.event.listen
import io.ib67.mods.storyteller.event.listenFabric
import io.ib67.mods.storyteller.dialog.session.DialogDirector
import io.ib67.mods.storyteller.dialog.session.DialogSessionRunner
import io.ib67.mods.storyteller.entity.BlockTrigger
import io.ib67.mods.storyteller.entity.Character
import io.ib67.mods.storyteller.entity.CharacterEvents
import io.ib67.mods.storyteller.entity.CollisionTrigger
import io.ib67.mods.storyteller.entity.InteractTrigger
import io.ib67.mods.storyteller.entity.TriggerEvents
import io.ib67.mods.storyteller.item.CustomItemRegistry
import io.ib67.mods.storyteller.item.ItemInteractionComponents
import io.ib67.mods.storyteller.item.ItemInteractionEvents
import io.ib67.mods.storyteller.net.DebugStateBroadcaster
import io.ib67.mods.storyteller.net.DebugStatePayload
import io.ib67.mods.storyteller.npc.NpcRegistry
import io.ib67.mods.storyteller.script.ScriptFunctionRegistry
import io.ib67.mods.storyteller.script.ScriptFunctionRunner
import io.ib67.mods.storyteller.settings.StorytellerConfigLoader
import io.ib67.mods.storyteller.settings.StorytellerGlobalConfig
import io.ib67.mods.storyteller.settings.StorytellerSettingsRegistry
import io.ib67.mods.storyteller.state.StateManager
import net.fabricmc.api.ModInitializer
import net.fabricmc.fabric.api.command.v2.ArgumentTypeRegistry
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.ServerStarting
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.EndDataPackReload
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.ServerStopped
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry
import net.fabricmc.fabric.api.`object`.builder.v1.entity.FabricDefaultAttributeRegistry
import net.fabricmc.fabric.api.resource.v1.DataResourceLoader
import net.fabricmc.fabric.api.resource.v1.ResourceLoader
import net.minecraft.commands.synchronization.SingletonArgumentInfo
import net.minecraft.core.Registry
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.core.registries.Registries
import net.minecraft.resources.Identifier
import net.minecraft.resources.ResourceKey
import net.minecraft.server.packs.PackType
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.EntityType
import net.minecraft.world.entity.MobCategory
import org.slf4j.LoggerFactory

internal val LOGGER = LoggerFactory.getLogger("storyteller")

class Storyteller : ModInitializer {

    private val settingsRegistry = StorytellerSettingsRegistry()
    private val customItems = CustomItemRegistry()
    private val dialogScripts = DialogScriptRegistry(events, settingsRegistry::load)
    private val stateManager = StateManager(dialogScripts)
    private val scriptFunctions = ScriptFunctionRegistry()
    private val scriptRunner = ScriptFunctionRunner()
    private val configLoader = StorytellerConfigLoader(settingsRegistry, scriptFunctions, scriptRunner)
    private val npcRegistry = NpcRegistry(customItems, scriptRunner) { configLoader.current }
    private val commandExecutor = CommandExecutor()
    private val interactionComponents = ItemInteractionComponents.register()
    private val actionRenderer = NpcDialogueTextRenderer(npcRegistry)
    private val debugActionRenderer = DebugActionRenderer(actionRenderer)
    private val conditionEvaluator = ScriptConditionEvaluator()
    private val director = DialogDirector(stateManager, dialogScripts) {
        stateManager.globalState[KnownKeys.DIALOG_INTERVAL_TICKS] ?: 1L
    }

    init {
        CommandTokenRegistry.bind(events)
        StateSelectorOptions(stateManager, conditionEvaluator)
        events.listen<ActionTickContext> {
            renderDialogue(it, actionRenderer, debugActionRenderer, commandExecutor)
        }
        events.listen(listener = ::playCharacterSpeech)
        DialogSessionRunner(
            conditionEvaluator,
            commandExecutor,
            stateManager,
            director,
            dialogScripts,
            events,
        )
        ItemInteractionEvents(interactionComponents, commandExecutor, events)
        TriggerEvents(commandExecutor, events)
        CharacterEvents(commandExecutor, events)
        DebugStateBroadcaster(debugToggle, events)
        StorytellerCommands(debugToggle, stateManager, director, events)
        ScriptRunCommand(scriptFunctions, scriptRunner, stateManager, events)
        ScriptCommands(
            stateManager,
            director,
            dialogScripts,
            conditionEvaluator,
            events,
        )
        ActionCommands(commandExecutor, stateManager, events)
        GiveItemCommand(customItems, events)
        if (globalConfig.announceWorld) {
            WorldAnnouncementBroadcaster(events)
        }
        events.listenFabric(ServerStarting {
            debugToggle.reset()
            configLoader.serverRunning = true
            npcRegistry.beginRuntimeReloads()
        })
        events.listenFabric(EndDataPackReload { _, manager, success ->
            npcRegistry.completeReload(manager, success)
        })
        events.listenFabric(ServerStopped {
            debugToggle.reset()
            actionRenderer.reset()
            conditionEvaluator.reset()
            dialogScripts.reset()
            CommandTokenRegistry.reset()
            npcRegistry.reset()
            customItems.install(emptyMap())
            scriptFunctions.install(emptyMap())
            settingsRegistry.reset()
            configLoader.reset()
        })
        FabricEvents(events)
    }

    private fun registerTriggerEntities() {
        registerEntity("collision_trigger", 1f, 1f) { type, level ->
            CollisionTrigger(type, level, commandExecutor, debugToggle.enabled)
        }
        registerEntity("interact_trigger", 1f, 1f) { type, level ->
            InteractTrigger(type, level, debugToggle.enabled)
        }
        registerEntity("block_trigger", 1f, 1f) { type, level ->
            BlockTrigger(type, level, debugToggle.enabled)
        }
    }

    private fun registerCharacterEntity() {
        val type = registerEntity("character", 0.6f, 1.8f) { type, level ->
            Character(type, level, npcRegistry)
        }
        FabricDefaultAttributeRegistry.register(type, Character.ATTRIBUTE_DEFAULTS)
    }

    private fun <T : Entity> registerEntity(
        id: String,
        width: Float,
        height: Float,
        factory: EntityType.EntityFactory<T>,
    ): EntityType<T> {
        val identifier = Identifier.fromNamespaceAndPath("storyteller", id)
        val key = ResourceKey.create(Registries.ENTITY_TYPE, identifier)
        val builder = EntityType.Builder.of(factory, MobCategory.MISC)
            .sized(width, height)
            .noLootTable()
        if (id != "character") builder.fireImmune()
        return Registry.register(BuiltInRegistries.ENTITY_TYPE, key, builder.build(key))
    }

    override fun onInitialize() {
        registerTriggerEntities()
        registerCharacterEntity()
        PayloadTypeRegistry.clientboundPlay().register(DebugStatePayload.TYPE, DebugStatePayload.CODEC)
        ArgumentTypeRegistry.registerArgumentType(
            Identifier.fromNamespaceAndPath("storyteller", "dialog_ref"),
            DialogRefArgument::class.java,
            SingletonArgumentInfo.contextFree { DialogRefArgument(dialogScripts) },
        )
        ArgumentTypeRegistry.registerArgumentType(
            Identifier.fromNamespaceAndPath("storyteller", "script_function"),
            ScriptFunctionArgument::class.java,
            SingletonArgumentInfo.contextFree { ScriptFunctionArgument() },
        )
        ArgumentTypeRegistry.registerArgumentType(
            Identifier.fromNamespaceAndPath("storyteller", "custom_item"),
            CustomItemArgument::class.java,
            SingletonArgumentInfo.contextFree { CustomItemArgument(customItems) },
        )
        val loader = ResourceLoader.get(PackType.SERVER_DATA)
        val dialogScriptsId = Identifier.fromNamespaceAndPath("storyteller", "dialog_scripts")
        loader.registerReloadListener(StorytellerSettingsRegistry.ID, settingsRegistry)
        DataResourceLoader.get().registerReloadListener(NpcRegistry.ID) { registries ->
            npcRegistry.useRegistries(registries)
            npcRegistry
        }
        loader.registerReloadListener(CustomItemRegistry.ID, customItems)
        loader.registerReloadListener(dialogScriptsId, dialogScripts)
        loader.registerReloadListener(ScriptFunctionRegistry.ID, scriptFunctions)
        loader.registerReloadListener(StorytellerConfigLoader.ID, configLoader)
        loader.addListenerOrdering(StorytellerSettingsRegistry.ID, dialogScriptsId)
        loader.addListenerOrdering(StorytellerSettingsRegistry.ID, StorytellerConfigLoader.ID)
        loader.addListenerOrdering(ScriptFunctionRegistry.ID, StorytellerConfigLoader.ID)
        loader.addListenerOrdering(StorytellerConfigLoader.ID, NpcRegistry.ID)
        loader.addListenerOrdering(CustomItemRegistry.ID, NpcRegistry.ID)
        loader.addListenerOrdering(StorytellerConfigLoader.ID, dialogScriptsId)
    }

    companion object {
        val events: EventBus = HierarchyEventBus()
        val debugToggle = DebugToggleEvent(events)
        val globalConfig = StorytellerGlobalConfig.load()
    }
}
