package com.replaymod.studio;

import com.replaymod.pathing.properties.CameraProperties;
import com.replaymod.pathing.properties.SpectatorProperty;
import com.replaymod.simplepathing.InterpolatorType;
import com.replaymod.simplepathing.SPTimeline;
import com.replaymod.replaystudio.pathing.serialize.TimelineSerialization;
import org.junit.Test;
import java.util.Collections;
import static org.junit.Assert.*;

public class ShotRecipeTest {
    private static final AutomatedShot.Pose POSE=new AutomatedShot.Pose(10,80,20,45,25,60);
    private static SPTimeline timeline() { SPTimeline t=new SPTimeline(); t.setDefaultInterpolatorType(InterpolatorType.CATMULL_ROM); return t; }
    private static ShotRecipe recipe() {
        ShotRecipe r=new ShotRecipe(); r.settings=new AutomatedShot.Settings();
        r.settings.replayIn=10000; r.settings.replayOut=16000;
        r.settings.kind=AutomatedShot.Kind.MOUNTED; r.settings.distanceStart=1.23456789;
        r.settings.curve=r.settings.curve.move(2,4,5,6).addAfter(1);
        r.settings.followPitch=false; r.settings.viewPitch=-12.5; r.settings.viewYaw=25;
        r.targetId=42; r.targetName="F-16"; r.targetPose=POSE; r.motion=false; return r;
    }
    private static AutomatedShot.Plan plan(ShotRecipe r) {
        return r.firstPerson?AutomatedShot.firstPerson(r.settings,r.targetId,r.targetPose,60000):AutomatedShot.generate(r.settings,t -> r.targetPose,60000);
    }
    private static SPTimeline reload(SPTimeline t) throws Exception {
        TimelineSerialization serializer=new TimelineSerialization(new SPTimeline(),null);
        SPTimeline loaded=new SPTimeline(serializer.deserialize(serializer.serialize(Collections.singletonMap("Shot",t.getTimeline()))).get("Shot"));
        loaded.setDefaultInterpolatorType(InterpolatorType.CATMULL_ROM); return loaded;
    }
    @Test public void settingsAndCurveSurviveSavingAndCurrentRetimedClocksWin() throws Exception {
        SPTimeline t=timeline(); ShotRecipe r=recipe(); AutomatedShot.place(t,plan(r),r,null);
        t=reload(t);
        ShotTiming timing=new ShotTiming(t);
        timing.apply(timing.plan(timing.whole(),20000,23000,9000,60000));
        ShotRecipe.Edit edit=ShotRecipe.edit(t,9000);
        assertEquals(0,edit.start); assertEquals(9000,edit.end);
        assertEquals(9000,edit.recipe.settings.duration); assertEquals(20000,edit.recipe.settings.replayIn); assertEquals(23000,edit.recipe.settings.replayOut);
        assertEquals(1.23456789,edit.recipe.settings.distanceStart,0);
        assertEquals(6,edit.recipe.settings.curve.points.size()); assertEquals(5,edit.recipe.settings.curve.points.get(3).y,0);
        assertFalse(edit.recipe.settings.followPitch); assertFalse(edit.recipe.motion);
        assertEquals(-12.5,edit.recipe.settings.viewPitch,0); assertEquals(60,edit.recipe.targetPose.roll,0);
    }
    @Test public void replacementChangesTheRangeInOneUndoAndRetainsTheNeighbour() {
        SPTimeline t=timeline(); ShotRecipe r=recipe(); AutomatedShot.place(t,plan(r),r,null);
        ShotRecipe neighbour=recipe(); neighbour.settings.outputStart=6050; neighbour.settings.replayIn=16000; neighbour.settings.replayOut=22000;
        AutomatedShot.place(t,plan(neighbour),neighbour,null);
        String before=ShotRecipe.edit(t,0).recipe.encode();
        double oldX=t.getPositionPath().getKeyframe(0).getValue(CameraProperties.POSITION).get().getLeft();
        ShotRecipe.Edit edit=ShotRecipe.edit(t,3000);
        edit.recipe.settings.distanceStart=8; edit.recipe.settings.duration=5000;
        AutomatedShot.place(t,plan(edit.recipe),edit.recipe,edit);
        assertEquals(5000,ShotRecipe.edit(t,0).end); assertNotNull(t.getPositionPath().getKeyframe(6050));
        assertFalse(oldX==t.getPositionPath().getKeyframe(0).getValue(CameraProperties.POSITION).get().getLeft());
        t.getTimeline().undoLastChange();
        assertEquals(before,ShotRecipe.edit(t,0).recipe.encode()); assertEquals(6000,ShotRecipe.edit(t,0).end);
        t.getTimeline().redoLastChange(); assertEquals(5000,ShotRecipe.edit(t,0).end);
    }
    @Test public void failedReplacementLeavesCameraClockAndUndoHistoryUntouched() {
        SPTimeline t=timeline(); ShotRecipe r=recipe(); AutomatedShot.place(t,plan(r),r,null);
        new ShotModel(t).save(-1,7000,18000,0,80,0,0,0,0);
        ShotRecipe.Edit edit=ShotRecipe.edit(t,0); edit.recipe.settings.duration=8000;
        Object undo=t.getTimeline().peekUndoStack(); int count=t.getPositionPath().getKeyframes().size();
        try { AutomatedShot.place(t,plan(edit.recipe),edit.recipe,edit); fail(); } catch(IllegalArgumentException expected) { }
        assertSame(undo,t.getTimeline().peekUndoStack()); assertEquals(count,t.getPositionPath().getKeyframes().size());
        assertEquals(6000,ShotRecipe.edit(t,0).end);
    }
    @Test public void playerViewSurvivesSaveLoadRetimeAndReplacementWithAMountedCamera() throws Exception {
        SPTimeline t=timeline(); ShotRecipe r=recipe(); r.firstPerson=true;
        AutomatedShot.place(t,plan(r),r,null); t=reload(t);
        t.getPositionPath().updateAll();
        assertEquals(Integer.valueOf(42),t.getPositionPath().getValue(SpectatorProperty.PROPERTY,3000).get());
        assertFalse(t.getPositionPath().getValue(CameraProperties.POSITION,3000).isPresent());
        assertTrue(ShotRecipe.edit(t,6000).recipe.firstPerson);
        ShotTiming timing=new ShotTiming(t); timing.apply(timing.plan(timing.whole(),10000,16000,12000,60000));
        ShotRecipe.Edit edit=ShotRecipe.edit(t,12000); assertEquals(12000,edit.recipe.settings.duration);
        edit.recipe.firstPerson=false; AutomatedShot.place(t,plan(edit.recipe),edit.recipe,edit);
        assertFalse(t.getPositionPath().getKeyframe(0).getValue(SpectatorProperty.PROPERTY).isPresent());
        t.getTimeline().undoLastChange(); assertTrue(ShotRecipe.edit(t,0).recipe.firstPerson);
    }
    @Test public void oldShotsExplainTheSampleEditingFallbackAndEmptyGapsAreNotEditableShots() {
        SPTimeline t=timeline(); ShotRecipe r=recipe(); AutomatedShot.place(t,plan(r));
        try { ShotRecipe.edit(t,0); fail(); } catch(IllegalArgumentException expected) { assertTrue(expected.getMessage().contains("Samples: On")); }
        try { ShotRecipe.edit(t,6100); fail(); } catch(IllegalArgumentException expected) { assertTrue(expected.getMessage().contains("incomplete")); }
    }
}
