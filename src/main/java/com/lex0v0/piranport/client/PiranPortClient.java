package com.lex0v0.piranport.client;

import com.lex0v0.piranport.PiranPort;
import com.lex0v0.piranport.client.event.ModClientEvents;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.client.gui.ConfigurationScreen;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;

// 仅在客户端注册独立客户端配置、Mod 总线渲染/界面/按键监听器与配置界面，保持专用服务器加载边界。
@Mod(value = PiranPort.MODID, dist = Dist.CLIENT)
public class PiranPortClient {
    public PiranPortClient(IEventBus modEventBus, ModContainer container) {
        container.registerConfig(ModConfig.Type.CLIENT, ClientConfig.SPEC);
        // 显式挂接客户端 Mod 总线，兼容 NeoForge 21.1.0+ 全系版本。
        modEventBus.register(ModClientEvents.class);
        // 在 Mods 界面中为公共与客户端配置生成图形界面。
        container.registerExtensionPoint(IConfigScreenFactory.class, ConfigurationScreen::new);
    }
}
