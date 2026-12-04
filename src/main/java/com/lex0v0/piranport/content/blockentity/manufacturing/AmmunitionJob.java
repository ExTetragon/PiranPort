package com.lex0v0.piranport.content.blockentity.manufacturing;

import com.lex0v0.piranport.content.recipe.AmmunitionFactoryRecipe;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;

// 整计划冻结配方，当前批次与成功入库次数分别保存。
public final class AmmunitionJob {
    public final UUID id;
    public final AmmunitionFactoryRecipe recipe;
    public final int totalRuns;
    public final int batchTicks;
    public int completedRuns,elapsed;
    public boolean inFlight,stopping;
    public AmmunitionJob(AmmunitionFactoryRecipe recipe,int runs){this(UUID.randomUUID(),recipe,runs,recipe.ticks());}
    public AmmunitionJob(AmmunitionFactoryRecipe recipe,int runs,int batchTicks){this(UUID.randomUUID(),recipe,runs,batchTicks);}
    private AmmunitionJob(UUID id,AmmunitionFactoryRecipe recipe,int runs,int batchTicks){this.id=id;this.recipe=recipe;this.totalRuns=runs;this.batchTicks=Math.max(1,batchTicks);}
    public int totalPieces(){return totalRuns*recipe.count();}
    public int completedPieces(){return completedRuns*recipe.count();}
    public int batchTicks(){return batchTicks;}
    public boolean finishedBatch(){return inFlight&&elapsed>=batchTicks;}
    public CompoundTag save(){
        CompoundTag t=new CompoundTag();t.putUUID("Id",id);t.put("Recipe",recipe.save());t.putInt("TotalRuns",totalRuns);
        if(batchTicks!=recipe.ticks())t.putInt("BatchTicks",batchTicks);t.putInt("CompletedRuns",completedRuns);t.putInt("Elapsed",elapsed);t.putBoolean("InFlight",inFlight);t.putBoolean("Stopping",stopping);return t;
    }
    public static AmmunitionJob load(CompoundTag t){
        var recipe=AmmunitionFactoryRecipe.load(t.getCompound("Recipe"));
        if(recipe==null||!t.hasUUID("Id"))return null;
        int runs=t.getInt("TotalRuns"),done=t.getInt("CompletedRuns"),elapsed=t.getInt("Elapsed");boolean flight=t.getBoolean("InFlight"),stop=t.getBoolean("Stopping");
        int batchTicks=t.contains("BatchTicks",net.minecraft.nbt.Tag.TAG_INT)?Math.max(1,t.getInt("BatchTicks")):recipe.ticks();
        if(runs<1||runs>Integer.MAX_VALUE/recipe.count()||done<0||done>=runs||elapsed<0||elapsed>batchTicks||(!flight&&(elapsed!=0||stop)))return null;
        var job=new AmmunitionJob(t.getUUID("Id"),recipe,runs,batchTicks);job.completedRuns=done;job.elapsed=elapsed;job.inFlight=flight;job.stopping=stop;return job;
    }
}
