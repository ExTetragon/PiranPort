package com.lex0v0.piranport.client.render.geo;

// GeckoLib 烘焙表引用变更哨兵：资源重载替换模型/动画表时立即触发客户端实例缓存失效。
public final class GeoCacheGuard {
    private Object bakedModels;
    private Object bakedAnimations;

    public boolean refresh(Object models, Object animations, Runnable onChange) {
        if (models == bakedModels && animations == bakedAnimations) return false;
        onChange.run();
        bakedModels = models;
        bakedAnimations = animations;
        return true;
    }

    public boolean refreshOnReload(Object models, Object animations, Runnable onReload) {
        if (models == bakedModels && animations == bakedAnimations) return false;
        boolean reloaded = bakedModels != null;
        if (reloaded) onReload.run();
        bakedModels = models;
        bakedAnimations = animations;
        return reloaded;
    }
}
