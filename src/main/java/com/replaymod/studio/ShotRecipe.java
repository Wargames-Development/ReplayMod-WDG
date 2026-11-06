package com.replaymod.studio;

import com.google.gson.Gson;
import com.replaymod.pathing.properties.TimestampProperty;
import com.replaymod.replaystudio.pathing.path.Keyframe;
import com.replaymod.simplepathing.SPTimeline;
import com.replaymod.simplepathing.properties.ShotGroupProperty;
import com.replaymod.simplepathing.properties.ShotRecipeProperty;
import java.util.ArrayList;
import java.util.List;

/** The editable inputs, kept independently of the baked camera samples. */
public final class ShotRecipe {
    public int version=1;
    public AutomatedShot.Settings settings;
    public int targetId=-1;
    public String targetName="Fixed point";
    public AutomatedShot.Pose targetPose;
    public boolean motion=true,firstPerson;

    public String encode() { return new Gson().toJson(this); }
    public static ShotRecipe decode(String value) {
        try {
            if(value.length()>65536) throw new IllegalArgumentException();
            ShotRecipe recipe=new Gson().fromJson(value,ShotRecipe.class);
            if(recipe==null || recipe.version!=1 || recipe.settings==null || recipe.targetPose==null
                    || recipe.settings.curve==null || recipe.settings.kind==null || recipe.settings.ease==null
                    || recipe.settings.space==null) throw new IllegalArgumentException();
            // Run the curve constructor even for data loaded through Gson.
            recipe.settings.curve=new ShotCurve(recipe.settings.curve.points);
            return recipe;
        } catch(RuntimeException invalid) {
            throw new IllegalArgumentException("These saved auto-shot settings cannot be read. Use Samples: On to edit the camera keys.",invalid);
        }
    }
    public static final class Edit {
        public final ShotRecipe recipe;
        public final long start,end;
        final List<Keyframe> positions=new ArrayList<>(),clocks=new ArrayList<>();
        private Edit(SPTimeline timeline,List<Keyframe> members) {
            positions.addAll(members); start=members.get(0).getTime(); end=members.get(members.size()-1).getTime();
            recipe=decode(members.get(0).getValue(ShotRecipeProperty.PROPERTY).orElseThrow(() ->
                    new IllegalArgumentException("This older auto shot has no saved settings. Use Samples: On to adjust its keys; newly placed shots support Edit auto shot.")));
            for(Keyframe key:timeline.getTimePath().getKeyframes()) if(key.getTime()>=start && key.getTime()<=end) clocks.add(key);
            // Timing edits move the keys, so the live clocks take precedence over the original recipe.
            recipe.settings.outputStart=start; recipe.settings.duration=end-start;
            timeline.getTimePath().updateAll();
            recipe.settings.replayIn=timeline.getTimePath().getValue(TimestampProperty.PROPERTY,start).orElseThrow(() -> new IllegalArgumentException("The shot has no Replay In."));
            recipe.settings.replayOut=timeline.getTimePath().getValue(TimestampProperty.PROPERTY,end).orElseThrow(() -> new IllegalArgumentException("The shot has no Replay Out."));
        }
        void check(SPTimeline timeline) {
            for(Keyframe key:positions) if(timeline.getPositionPath().getKeyframe(key.getTime())!=key) throw new IllegalStateException("The shot changed. Reopen Edit auto shot.");
            for(Keyframe key:clocks) if(timeline.getTimePath().getKeyframe(key.getTime())!=key) throw new IllegalStateException("The shot timing changed. Reopen Edit auto shot.");
        }
    }
    public static Edit edit(SPTimeline timeline,long selected) {
        Keyframe chosen=timeline.getPositionPath().getKeyframe(selected);
        if(chosen==null) for(Keyframe key:timeline.getPositionPath().getKeyframes()) {
            if(key.getTime()>selected) break;
            chosen=key;
        }
        String tag=chosen==null?"":chosen.getValue(ShotGroupProperty.PROPERTY).orElse("");
        int colon=tag.indexOf(':');
        if(colon<1) throw new IllegalArgumentException("Select an auto-shot boundary or move the video cursor inside an auto shot first.");
        String prefix=tag.substring(0,colon)+":";
        List<Keyframe> members=new ArrayList<>();
        for(Keyframe key:timeline.getPositionPath().getKeyframes()) if(key.getValue(ShotGroupProperty.PROPERTY).orElse("").startsWith(prefix)) members.add(key);
        if(members.size()<2 || !members.get(0).getValue(ShotGroupProperty.PROPERTY).orElse("").endsWith(":start")
                || !members.get(members.size()-1).getValue(ShotGroupProperty.PROPERTY).orElse("").endsWith(":end")
                || selected<members.get(0).getTime() || selected>members.get(members.size()-1).getTime())
            throw new IllegalArgumentException("This shot's group is incomplete. Use Samples: On to edit the remaining keys.");
        long from=members.get(0).getTime(),to=members.get(members.size()-1).getTime();
        for(Keyframe key:timeline.getPositionPath().getKeyframes()) if(key.getTime()>=from && key.getTime()<=to && !members.contains(key))
            throw new IllegalArgumentException("This auto shot contains another camera key. Use Samples: On to edit it.");
        return new Edit(timeline,members);
    }
}
