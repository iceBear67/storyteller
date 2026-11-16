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
import io.ib67.mods.storyteller.dialog.runner.ActionRenderer
import io.ib67.mods.storyteller.dialog.runner.CommandExecutor
import io.ib67.mods.storyteller.dialog.runner.DebugActionRenderer
import io.ib67.mods.storyteller.dialog.runner.NpcDialogueTextRenderer
import io.ib67.mods.storyteller.dialog.runner.ScriptConditionEvaluator
import io.ib67.mods.storyteller.dialog.session.ActionTickEvent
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
import io.ib67.mods.storyteller.settings.StorytellerSettingsRegistry
import io.ib67.mods.storyteller.state.StateManager
import net.fabricmc.api.ModInitializer
import net.fabricmc.fabric.api.command.v2.ArgumentTypeRegistry
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents
import net.fabricmc.fabric.api.event.player.AttackBlockCallback
import net.fabricmc.fabric.api.event.player.AttackEntityCallback
import net.fabricmc.fabric.api.event.player.BlockEvents
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents
import net.fabricmc.fabric.api.event.player.UseBlockCallback
import net.fabricmc.fabric.api.event.player.UseEntityCallback
import net.fabricmc.fabric.api.event.player.UseItemCallback
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents
import net.fabricmc.fabric.api.`object`.builder.v1.entity.FabricDefaultAttributeRegistry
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
import net.minecraft.world.entity.Mob
import net.minecraft.world.entity.MobCategory
import org.slf4j.LoggerFactory

internal val LOGGER = LoggerFactory.getLogger("storyteller")

class Storyteller : ModInitializer {

    private val settingsRegistry = StorytellerSettingsRegistry()
    private val npcRegistry = NpcRegistry()
    private val customItems = CustomItemRegistry()
    private val dialogScripts = DialogScriptRegistry(settingsRegistry::load)
    private val stateManager = StateManager(
        ServerLifecycleEvents.SERVER_STARTED,
        ServerLifecycleEvents.BEFORE_SAVE,
        ServerLifecycleEvents.SERVER_STOPPING,
        ServerPlayConnectionEvents.JOIN,
        ServerPlayConnectionEvents.DISCONNECT,
        dialogScripts,
    )
    private val scriptFunctions = ScriptFunctionRegistry()
    private val scriptRunner = ScriptFunctionRunner()
    private val configLoader = StorytellerConfigLoader(settingsRegistry, scriptFunctions, scriptRunner)
    private val commandExecutor = CommandExecutor()
    private val interactionComponents = ItemInteractionComponents.register()
    private val actionTickEvent = ActionTickEvent()
    private val actionRenderer: ActionRenderer = NpcDialogueTextRenderer(npcRegistry)
    private val debugActionRenderer = DebugActionRenderer(actionRenderer)
    private val conditionEvaluator = ScriptConditionEvaluator()
    private val director = DialogDirector(stateManager, dialogScripts) {
        stateManager.globalState[KnownKeys.DIALOG_INTERVAL_TICKS] ?: 1L
    }

    init {
        CommandTokenRegistry.bind(dialogScripts.reloadEvent)
        StateSelectorOptions(stateManager, conditionEvaluator)
        actionTickEvent.register {
            renderDialogue(it, actionRenderer, debugActionRenderer, commandExecutor)
        }
        actionTickEvent.register(::playCharacterSpeech)
        DialogSessionRunner(
            conditionEvaluator,
            commandExecutor,
            stateManager,
            director,
            dialogScripts,
            actionTickEvent,
            ServerTickEvents.END_SERVER_TICK,
        )
        ItemInteractionEvents(
            interactionComponents,
            commandExecutor,
            UseItemCallback.EVENT,
            UseBlockCallback.EVENT,
            UseEntityCallback.EVENT,
            AttackEntityCallback.EVENT,
            AttackBlockCallback.EVENT,
        )
        TriggerEvents(
            commandExecutor,
            debugToggle,
            ServerLifecycleEvents.SERVER_STARTED,
            UseEntityCallback.EVENT,
            AttackEntityCallback.EVENT,
            PlayerBlockBreakEvents.AFTER,
            BlockEvents.USE_ITEM_ON,
        )
        CharacterEvents(commandExecutor, UseEntityCallback.EVENT, AttackEntityCallback.EVENT)
        DebugStateBroadcaster(debugToggle, ServerLifecycleEvents.SERVER_STARTED, ServerPlayConnectionEvents.JOIN)
        StorytellerCommands(debugToggle, stateManager, director, CommandRegistrationCallback.EVENT)
        ScriptRunCommand(scriptFunctions, scriptRunner, stateManager, CommandRegistrationCallback.EVENT)
        ScriptCommands(
            stateManager,
            director,
            dialogScripts,
            conditionEvaluator,
            CommandRegistrationCallback.EVENT,
        )
        ActionCommands(commandExecutor, stateManager, CommandRegistrationCallback.EVENT)
        GiveItemCommand(customItems, CommandRegistrationCallback.EVENT)
        WorldAnnouncementBroadcaster(ServerTickEvents.END_SERVER_TICK)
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
        FabricDefaultAttributeRegistry.register(type, Mob.createMobAttributes())
    }

    private fun <T : Entity> registerEntity(
        id: String,
        width: Float,
        height: Float,
        factory: EntityType.EntityFactory<T>,
    ): EntityType<T> {
        val identifier = Identifier.fromNamespaceAndPath("storyteller", id)
        val key = ResourceKey.create(Registries.ENTITY_TYPE, identifier)
        val type = EntityType.Builder.of(factory, MobCategory.MISC)
            .sized(width, height)
            .noLootTable()
            .fireImmune()
            .build(key)
        return Registry.register(BuiltInRegistries.ENTITY_TYPE, key, type)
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
        loader.registerReloadListener(NpcRegistry.ID, npcRegistry)
        loader.registerReloadListener(CustomItemRegistry.ID, customItems)
        loader.registerReloadListener(dialogScriptsId, dialogScripts)
        loader.registerReloadListener(ScriptFunctionRegistry.ID, scriptFunctions)
        loader.registerReloadListener(StorytellerConfigLoader.ID, configLoader)
        loader.addListenerOrdering(StorytellerSettingsRegistry.ID, dialogScriptsId)
        loader.addListenerOrdering(StorytellerSettingsRegistry.ID, StorytellerConfigLoader.ID)
        loader.addListenerOrdering(ScriptFunctionRegistry.ID, StorytellerConfigLoader.ID)
        loader.addListenerOrdering(StorytellerConfigLoader.ID, dialogScriptsId)
    }

    companion object {
        val debugToggle = DebugToggleEvent()
    }
}
