package pl.cooldownview;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.minecraft.client.Minecraft;

public final class CooldownViewClient implements ClientModInitializer {

    private static boolean pendingOpen;

    @Override
    public void onInitializeClient() {
        Cfg.load();

        ClientTickEvents.END_CLIENT_TICK.register(CooldownViewClient::tick);

        HudRenderCallback.EVENT.register((graphics, tickCounter) -> HudDraw.renderHud(graphics));

        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) ->
                dispatcher.register(ClientCommandManager.literal("cdhud")
                        .executes(ctx -> {
                            pendingOpen = true;
                            return 1;
                        })
                        .then(ClientCommandManager.literal("info").executes(ctx -> {
                            Tracker.info(Minecraft.getInstance());
                            return 1;
                        }))));
    }

    private static void tick(Minecraft mc) {
        Tracker.tick(mc);
        if (pendingOpen && mc.screen == null) {
            pendingOpen = false;
            mc.setScreen(new EditScreen());
        }
    }
}
