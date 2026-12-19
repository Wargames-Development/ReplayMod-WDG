package com.replaymod.studio;

import com.replaymod.replay.ReplayHandler;
import com.replaymod.replay.camera.CameraEntity;
import com.replaymod.simplepathing.ReplayModSimplePathing;
import net.minecraft.client.gui.GuiTextField;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.renderer.Tessellator;
import org.lwjgl.opengl.GL11;
import org.lwjgl.input.Keyboard;
import java.io.InputStream;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.FutureTask;

/** A non-destructive shot draft, with background vehicle-track loading and explicit placement. */
public final class StudioAutoShot extends StudioScreen {
    private static final int HISTORY_LIMIT=32;
    private final Deque<CurveState> undoCurves=new ArrayDeque<>(),redoCurves=new ArrayDeque<>();
    private final CinematicEditor parent;
    private final ReplayHandler replay;
    private AutomatedShot.Kind kind=AutomatedShot.Kind.ORBIT;
    private AutomatedShot.Ease easing=AutomatedShot.Ease.IN_OUT;
    private AutomatedShot.Space space=AutomatedShot.Space.VEHICLE;
    private ShotCurve curve=ShotCurve.flat(),dragStartCurve;
    private ShotDiagram.View view=ShotDiagram.View.TOP;
    private ShotDiagram diagram;
    private int selectedPoint,draggingPoint=-1,dragX,dragY,curveRevision,samplesPerSecond=60;
    private AutomatedShot.Frame dragHandle;
    private List<ShotTargets.Target> targets;
    private int target=-1,loadedId=Integer.MIN_VALUE,loadingId=Integer.MIN_VALUE;
    private boolean motion=true,firstPerson;
    private ShotRecipe.Edit editing;
    private ShotRecipe restored;
    private boolean followYaw=true,followPitch=true,followRoll=true;
    private FutureTask<RecordedVehicleTrack> loading;
    private RecordedVehicleTrack track;
    private GuiTextField output,duration,in,out,px,py,pz,d0,d1,h0,h1,a0,a1,focus,r0,r1,lookPitch;
    private AutomatedShot.Plan proposal;
    private String observed="",generated="",draftError="";
    private long changedAt;
    private final long initialOutput;
    private ShotOverview overview;
    public StudioAutoShot(CinematicEditor parent,ReplayHandler replay,long at) {
        this.parent=parent; this.replay=replay; initialOutput=at;
        canvasWidth=1120; canvasHeight=720;
    }
    public StudioAutoShot(CinematicEditor parent,ReplayHandler replay,ShotRecipe.Edit edit) {
        this(parent,replay,edit.start); editing=edit; restored=edit.recipe;
        kind=restored.settings.kind; easing=restored.settings.ease; space=restored.settings.space;
        curve=restored.settings.curve; motion=restored.motion; firstPerson=restored.firstPerson;
        samplesPerSecond=restored.settings.samplesPerSecond;
        followYaw=restored.settings.followYaw; followPitch=restored.settings.followPitch; followRoll=restored.settings.followRoll;
    }
    @Override protected StudioViewport createViewport() { return new StudioViewport(width,height,1120,720,true); }
    @Override protected void build() {
        cancelledDrag(); diagram=null;
        CameraEntity camera=replay.getCameraEntity();
        if(camera==null) throw new IllegalStateException("Wait for the replay camera to finish loading.");
        if(targets==null) {
            targets=firstPerson?ShotTargets.players(mc,camera):ShotTargets.collect(mc,camera);
            target=firstPerson?(targets.isEmpty()?-1:0):ShotTargets.aimed(targets,camera);
            if(restored!=null) {
                target=-1;
                for(int i=0;i<targets.size();i++) if(targets.get(i).id==restored.targetId) target=i;
                if(target<0 && restored.targetId!=-1) {
                    targets.add(new ShotTargets.Target(restored.targetId,restored.targetName,restored.targetPose)); target=targets.size()-1;
                }
                if(target>=0) targets.set(target,new ShotTargets.Target(restored.targetId,restored.targetName,restored.targetPose));
            }
        }
        styledButton(1,20,52,90,"Orbit").highlight(!firstPerson && kind==AutomatedShot.Kind.ORBIT);
        styledButton(2,118,52,90,"Follow").highlight(!firstPerson && kind==AutomatedShot.Kind.FOLLOW);
        styledButton(3,216,52,90,"Fly-by").highlight(!firstPerson && kind==AutomatedShot.Kind.FLY_BY);
        styledButton(24,314,52,90,"Mounted").highlight(!firstPerson && kind==AutomatedShot.Kind.MOUNTED);
        styledButton(28,412,52,108,"First person").highlight(firstPerson);
        button(99,canvasWidth-150,14,130,"Back to editor");
        output=field(20,133,160,text(output,StudioTime.format(initialOutput)));
        duration=field(204,133,160,text(duration,"0:06.000"));
        in=field(20,169,160,text(in,StudioTime.format(replay.getReplaySender().currentTimeStamp())));
        int end=Math.min(replay.getReplayDuration(),replay.getReplaySender().currentTimeStamp()+6000);
        out=field(204,169,160,text(out,StudioTime.format(end)));
        button(4,20,194,108,"Set action 1x"); button(5,138,194,108,"Freeze action"); button(6,256,194,108,"Append");
        button(7,20,242,344,target<0?(firstPerson?"Target: choose a recorded player":"Target: fixed point"):"Target: "+targets.get(target).name+" (#"+targets.get(target).id+")");
        button(8,20,268,164,"Pick aimed / nearby"); button(9,200,268,164,firstPerson?"Recorded player view":target<0?"Fixed point":motion?"Target motion: On":"Target motion: Off").enabled=target>=0 && !firstPerson;
        AutomatedShot.Pose p=target<0?pointAhead(camera):targets.get(target).pose;
        px=field(20,311,106,text(px,num(p.x))); py=field(139,311,106,text(py,num(p.y))); pz=field(258,311,106,text(pz,num(p.z)));
        boolean point=target<0 || !motion; px.setEnabled(point); py.setEnabled(point); pz.setEnabled(point);
        d0=field(20,371,160,text(d0,kind==AutomatedShot.Kind.FLY_BY?"12":"24")); d1=field(204,371,160,text(d1,kind==AutomatedShot.Kind.FLY_BY?"12":"24"));
        h0=field(20,410,160,text(h0,"10")); h1=field(204,410,160,text(h1,"10"));
        a0=field(20,449,160,text(a0,kind==AutomatedShot.Kind.FLY_BY?"-50":"180"));
        a1=field(204,449,160,text(a1,kind==AutomatedShot.Kind.ORBIT?"360":kind==AutomatedShot.Kind.FLY_BY?"50":"180"));
        focus=field(20,488,106,text(focus,"2")); r0=field(139,488,106,text(r0,"0")); r1=field(258,488,106,text(r1,"0"));
        if(!firstPerson && kind==AutomatedShot.Kind.MOUNTED) {
            lookPitch=field(530,52,76,text(lookPitch,"0"));
            button(25,616,52,150,"Follow yaw: "+(followYaw?"On":"Off"));
            button(26,776,52,150,"Follow pitch: "+(followPitch?"On":"Off"));
            button(27,936,52,150,"Follow roll: "+(followRoll?"On":"Off"));
        }
        button(10,20,517,344,"Camera easing: "+easeName());
        button(11,20,551,164,"Refresh draft");
        if(!firstPerson) button(29,200,551,164,"Cockpit preset");
        button(12,canvasWidth-374,canvasHeight-62,160,editing==null?"Place shot":"Apply shot");
        styledButton(13,canvasWidth-200,canvasHeight-62,180,editing==null?"Place & preview":"Apply & preview").highlight(true);
        button(14,414,130,236,"Reference: "+(space==AutomatedShot.Space.VEHICLE?"Vehicle relative":kind==AutomatedShot.Kind.MOUNTED?"Frozen mount at In":"World relative"));
        button(15,660,130,140,view==ShotDiagram.View.TOP?"View: Top (X/Z)":"View: Side (X/Y)");
        button(16,810,130,130,"Reset path"); button(17,950,130,140,"Fit view");
        button(18,414,canvasHeight-180,50,"<"); button(19,474,canvasHeight-180,50,">");
        button(20,534,canvasHeight-180,140,"Add after point"); styledButton(21,684,canvasHeight-180,130,"Remove point").danger();
        button(22,824,canvasHeight-180,130,"Undo [Ctrl+Z]"); button(23,964,canvasHeight-180,130,"Redo [Ctrl+Y]");
        if(restored!=null) { restoreFields(restored); restored=null; }
        if(firstPerson) {
            for(int i=4;i<fields.size();i++) fields.get(i).setEnabled(false);
            for(Object value:buttonList) {
                GuiButton b=(GuiButton)value;
                if(b.id==5 || b.id==9 || b.id==10 || b.id>=14 && b.id<=27) b.enabled=false;
            }
        }
    }
    private static String exact(double value) { return Double.toString(value); }
    private void restoreFields(ShotRecipe recipe) {
        AutomatedShot.Settings s=recipe.settings;
        output.setText(StudioTime.format(s.outputStart)); duration.setText(StudioTime.format(s.duration));
        in.setText(StudioTime.format(s.replayIn)); out.setText(StudioTime.format(s.replayOut));
        px.setText(exact(recipe.targetPose.x)); py.setText(exact(recipe.targetPose.y)); pz.setText(exact(recipe.targetPose.z));
        d0.setText(exact(s.distanceStart)); d1.setText(exact(s.distanceEnd)); h0.setText(exact(s.heightStart)); h1.setText(exact(s.heightEnd));
        a0.setText(exact(s.angleStart)); a1.setText(exact(kind==AutomatedShot.Kind.FOLLOW?s.angleStart+s.angleChange:s.angleChange));
        focus.setText(exact(kind==AutomatedShot.Kind.MOUNTED?s.viewYaw:s.focusHeight)); r0.setText(exact(s.rollStart)); r1.setText(exact(s.rollEnd));
        if(lookPitch!=null) lookPitch.setText(exact(s.viewPitch));
    }
    private ShotRecipe recipe() {
        ShotRecipe recipe=new ShotRecipe(); recipe.settings=settings(); recipe.motion=motion; recipe.firstPerson=firstPerson;
        recipe.targetId=target<0?-1:targets.get(target).id; recipe.targetName=target<0?"Fixed point":targets.get(target).name;
        AutomatedShot.Pose p=target<0?new AutomatedShot.Pose(0,0,0,0):targets.get(target).pose;
        recipe.targetPose=firstPerson?p:new AutomatedShot.Pose(StudioTime.number(px.getText(),"Target X"),StudioTime.number(py.getText(),"Target Y"),StudioTime.number(pz.getText(),"Target Z"),p.yaw,p.pitch,p.roll);
        return recipe;
    }
    private static String text(GuiTextField field,String fallback) { return field==null?fallback:field.getText(); }
    private static String num(double n) { return String.format(Locale.ROOT,"%.3f",n); }
    private static AutomatedShot.Pose pointAhead(CameraEntity c) {
        double yaw=Math.toRadians(c.rotationYaw),pitch=Math.toRadians(c.rotationPitch);
        return new AutomatedShot.Pose(c.posX-Math.sin(yaw)*Math.cos(pitch)*30,c.posY-Math.sin(pitch)*30,c.posZ+Math.cos(yaw)*Math.cos(pitch)*30,0);
    }
    private String easeName() { return new String[]{"Linear","Ease in / out","Ease in","Ease out"}[easing.ordinal()]; }
    @Override protected String fieldHelp(int index) {
        if(!firstPerson && kind==AutomatedShot.Kind.MOUNTED) switch(index) {
            case 7: case 8: return "Side offset\nLocal X in blocks. Use opposite signs for the two wings; keep start and end equal for a fixed mount.";
            case 9: case 10: return "Up offset\nBlocks above the aircraft origin in its own coordinate system. This offset banks and pitches with the aircraft.";
            case 11: case 12: return "Forward offset\nLocal Z in blocks. Positive is toward the nose; negative is toward the tail.";
            case 13: return "Look yaw\nView angle relative to the enabled aircraft rotation axes. Zero looks forward; 180 looks backward.";
            case 14: case 15: return "View roll offset\nAdditional camera tilt in degrees, after the enabled aircraft rotation axes. Keep both values zero for a rigid mount.";
            case 16: return "Look pitch\nView angle in degrees. Positive looks down; negative looks up. This is composed with the enabled aircraft rotation axes.";
        }
        return super.fieldHelp(index);
    }
    private String signature() {
        StringBuilder s=new StringBuilder(firstPerson+"/"+kind+"/"+easing+"/"+space+"/"+curveRevision+"/"+(target<0?"point":targets.get(target).id)+"/"+motion+"/"+followYaw+"/"+followPitch+"/"+followRoll);
        for(GuiTextField f:fields) s.append('/').append(f.getText()); return s.toString();
    }
    private AutomatedShot.Settings settings() {
        AutomatedShot.Settings s=new AutomatedShot.Settings(); s.kind=kind; s.ease=easing;
        s.space=space; s.curve=curve; s.samplesPerSecond=samplesPerSecond;
        s.outputStart=StudioTime.parse(output.getText()); s.duration=StudioTime.parse(duration.getText());
        long from=StudioTime.parse(in.getText()),to=StudioTime.parse(out.getText());
        if(from>Integer.MAX_VALUE || to>Integer.MAX_VALUE) throw new IllegalArgumentException("Replay time is outside this recording.");
        s.replayIn=(int)from; s.replayOut=(int)to;
        s.distanceStart=StudioTime.number(d0.getText(),"Starting distance"); s.distanceEnd=StudioTime.number(d1.getText(),"Ending distance");
        s.heightStart=StudioTime.number(h0.getText(),"Starting height"); s.heightEnd=StudioTime.number(h1.getText(),"Ending height");
        s.angleStart=StudioTime.number(a0.getText(),"Starting angle / travel"); s.angleChange=StudioTime.number(a1.getText(),"Ending angle / travel");
        if(kind==AutomatedShot.Kind.FOLLOW) s.angleChange-=s.angleStart;
        s.focusHeight=StudioTime.number(focus.getText(),"Focus height"); s.rollStart=StudioTime.number(r0.getText(),"Starting roll"); s.rollEnd=StudioTime.number(r1.getText(),"Ending roll");
        if(!firstPerson && kind==AutomatedShot.Kind.MOUNTED) {
            s.viewYaw=s.focusHeight; s.viewPitch=StudioTime.number(lookPitch.getText(),"Look pitch");
            s.followYaw=followYaw; s.followPitch=followPitch; s.followRoll=followRoll;
        }
        return s;
    }
    private void refreshDraft() {
        proposal=null; draftError="";
        AutomatedShot.Settings settings=settings();
        if(firstPerson) {
            if(target<0) throw new IllegalArgumentException("Choose a recorded player. Move the replay to a time when they are loaded, then Pick aimed / nearby.");
            AutomatedShot.Plan plan=AutomatedShot.firstPerson(settings,targets.get(target).id,targets.get(target).pose,replay.getReplayDuration());
            AutomatedShot.validatePlacement(ReplayModSimplePathing.instance.getCurrentTimeline(),plan,editing);
            proposal=plan; generated=signature(); observed=generated; return;
        }
        if(kind==AutomatedShot.Kind.MOUNTED && target<0) throw new IllegalArgumentException("Pick a vehicle for a mounted camera. Side / Up / Forward set its attachment offset.");
        AutomatedShot.Target targetPose;
        if(target>=0 && motion) {
            int id=targets.get(target).id;
            if(track==null || loadedId!=id) {
                if(loading==null || loadingId!=id) loadTrack(id);
                return;
            }
            targetPose=track;
        } else {
            AutomatedShot.Pose selected=target<0?new AutomatedShot.Pose(0,0,0,0):targets.get(target).pose;
            AutomatedShot.Pose pose=new AutomatedShot.Pose(StudioTime.number(px.getText(),"Target X"),StudioTime.number(py.getText(),"Target Y"),StudioTime.number(pz.getText(),"Target Z"),selected.yaw,selected.pitch,selected.roll);
            targetPose=unused -> pose;
        }
        AutomatedShot.Plan generatedPlan=AutomatedShot.generate(settings,targetPose,replay.getReplayDuration());
        AutomatedShot.validatePlacement(ReplayModSimplePathing.instance.getCurrentTimeline(),generatedPlan,editing);
        proposal=generatedPlan;
        generated=signature();
        observed=generated;
    }
    private void loadTrack(int id) {
        if(loading!=null) loading.cancel(true);
        loadingId=id;
        loading=new FutureTask<>(() -> {
            com.google.common.base.Optional<InputStream> stream=replay.getReplayFile().get("recording.tmcpr");
            if(!stream.isPresent()) throw new java.io.IOException("This recording has no packet stream.");
            try(InputStream input=stream.get()) { return RecordedVehicleTrack.read(input,id); }
        });
        Thread worker=new Thread(loading,"ReplayMod automated vehicle shot"); worker.setDaemon(true); worker.start();
    }
    private void discardTargetDraft() {
        // An old worker's failure must not block the newly selected target.
        if(loading!=null) { loading.cancel(true); loading=null; }
        proposal=null; observed=""; draftError="";
    }
    private void pollDraft() {
        if(loading!=null && loading.isDone()) {
            try { track=loading.get(); loadedId=loadingId; observed=""; }
            catch(Exception error) { Throwable cause=error.getCause()==null?error:error.getCause(); draftError=cause.getMessage()==null?"Could not read vehicle motion.":cause.getMessage(); }
            loading=null;
        }
        String current=signature();
        if(!current.equals(observed)) { observed=current; changedAt=System.currentTimeMillis(); proposal=null; diagram=null; draftError=""; }
        if(proposal==null && loading==null && draftError.isEmpty() && System.currentTimeMillis()-changedAt>=250) {
            try { refreshDraft(); } catch(IllegalArgumentException | IllegalStateException error) { draftError=error.getMessage(); }
        }
    }
    @Override protected void drawContent(int mouseX,int mouseY,float partialTicks) {
        pollDraft();
        drawRect(0,0,canvasWidth,canvasHeight,BACKGROUND);
        drawRect(0,0,canvasWidth,42,PANEL);
        drawRect(0,42,canvasWidth,80,BAR);
        label(editing==null?"ReplayMod  /  New automated shot":"ReplayMod  /  Edit automated shot",20,18,TEXT);
        panel(8,86,370,canvasHeight-106,"Timing");
        panel(394,86,canvasWidth-410,canvasHeight-106,"Path preview");
        section("Target",20,223,344);
        section("Camera transform",20,336,344);
        drawRect(394,canvasHeight-76,canvasWidth-16,canvasHeight-75,EDGE);
        label("Video start",20,121,MUTED); label("Video duration",204,121,MUTED);
        label("Replay In",20,157,MUTED); label("Replay Out",204,157,MUTED);
        label("X",20,299,MUTED); label("Y",139,299,MUTED); label("Z",258,299,MUTED);
        boolean mounted=!firstPerson && kind==AutomatedShot.Kind.MOUNTED;
        if(mounted) label("Look pitch",530,42,MUTED);
        String distance=kind==AutomatedShot.Kind.FLY_BY || mounted?"Side offset":"Distance";
        label(distance+" start",20,359,MUTED); label(distance+" end",204,359,MUTED);
        label(mounted?"Up start":"Height start",20,398,MUTED); label(mounted?"Up end":"Height end",204,398,MUTED);
        label(mounted?"Forward start":kind==AutomatedShot.Kind.FLY_BY?"Along-track start":kind==AutomatedShot.Kind.ORBIT?"Start angle":"Bearing start",20,437,MUTED);
        label(mounted?"Forward end":kind==AutomatedShot.Kind.FLY_BY?"Along-track end":kind==AutomatedShot.Kind.ORBIT?"Sweep degrees":"Bearing end",204,437,MUTED);
        label(mounted?"Look yaw":"Focus height",20,476,MUTED); label("Roll start",139,476,MUTED); label("Roll end",258,476,MUTED);
        label(mounted?"Local blocks: side / up / forward":"Follow bearing: 0 front / 180 behind",20,590,MUTED);
        label("Easing changes camera motion.",20,608,MUTED);
        if(!firstPerson) {
            label("Drag points in Top (X/Z) or Side (X/Y) view.",20,634,TEXT);
            label("Camera path",20,652,ACCENT);
            label("Target path",110,652,ACTION);
        }
        label(editing!=null?"Apply replaces this shot and its edited samples.":firstPerson?"Set Replay In / Out and duration.":"Click a draft point to select it in the preview.",408,canvasHeight-56,editing!=null?WARNING:MUTED);
        String guidance=target<0?"Fixed point selected: pick a vehicle for a moving shot.":!motion?"Target motion is Off: this shot uses a fixed position.":in.getText().equals(out.getText())?"Replay In = Out: action is frozen. Set action 1x for motion.":mounted?(space==AutomatedShot.Space.WORLD?"Mount frozen at Replay In. Use Vehicle relative to follow.":"Mount follows the full body pose; toggles control view rotation."):space==AutomatedShot.Space.WORLD?"Path anchored at Replay In; aim tracks the moving vehicle.":"Path follows vehicle position and heading; pitch / bank stay independent.";
        label(fontRendererObj.trimStringToWidth(firstPerson?"Choose a recorded player for this point of view.":guidance,canvasWidth-450),408,117,MUTED);
        drawRect(414,166,canvasWidth-36,canvasHeight-214,INSET);
        if(proposal!=null && firstPerson) {
            label("Recorded player view: aim, hands and held items follow the player.",414,190,TEXT);
            label("Choose a pilot / gunner for their view; Cockpit preset makes a rigid vehicle camera.",414,214,MUTED);
            label("Camera offsets and path points do not apply to player-view shots.",414,238,MUTED);
            label("Video "+StudioTime.format(proposal.start())+" - "+StudioTime.format(proposal.end()),414,266,ACCENT);
        } else if(proposal!=null) {
            drawDiagram(proposal,414,166,canvasWidth-450,canvasHeight-380);
            AutomatedShot.Frame handle=proposal.handles.get(selectedPoint);
            label("Point "+(selectedPoint+1)+" / "+curve.points.size()+"  |  Video "+StudioTime.format(handle.time)+"  |  Height "+num(handle.y),414,canvasHeight-200,TEXT);
            String stats=proposal.frames.size()+" samples  |  "+String.format(Locale.ROOT,"%.3fx action",proposal.speed());
            label(stats,canvasWidth-36-fontRendererObj.getStringWidth(stats),canvasHeight-200,ACCENT);
        } else {
            String status=loading!=null?"Reading recorded vehicle motion...":draftError.isEmpty()?"Updating draft...":draftError;
            List<String> lines=fontRendererObj.listFormattedStringToWidth(status,canvasWidth-454);
            for(int i=0;i<Math.min(7,lines.size());i++) label(lines.get(i),426,180+i*14,draftError.isEmpty()?MUTED:WARNING);
        }
        // The editor cannot change while this modal is open. Collapse its generated samples once.
        if(overview==null) overview=new ShotOverview(ReplayModSimplePathing.instance.getCurrentTimeline(),parent.videoCursor(),editing);
        overview.layout(canvasWidth,canvasHeight,output.getText(),duration.getText());
        overview.draw(fontRendererObj,mouseX,mouseY,firstPerson?null:proposal,selectedPoint,!draftError.isEmpty());
        boolean ready=proposal!=null && generated.equals(signature());
        for(Object value:buttonList) {
            GuiButton button=(GuiButton)value;
            if(button.id==12 || button.id==13) button.enabled=ready;
            if(button.id==18 || button.id==19) button.enabled=ready && !firstPerson;
            if(button.id==20) button.enabled=ready && !firstPerson && curve.canAddAfter(selectedPoint);
            if(button.id==21) button.enabled=ready && !firstPerson && selectedPoint>0 && selectedPoint<curve.points.size()-1;
            if(button.id==22) button.enabled=!firstPerson && (!undoCurves.isEmpty() || dragStartCurve!=null && !sameCurve(curve,dragStartCurve));
            if(button.id==23) button.enabled=!firstPerson && !redoCurves.isEmpty();
        }
    }
    private void drawDiagram(AutomatedShot.Plan p,int left,int top,int width,int height) {
        if(height<50) return;
        for (int x=left; x<left+width; x+=32) drawRect(x,top,x+1,top+height,StudioPalette.ROW);
        for (int y=top; y<top+height; y+=32) drawRect(left,y,left+width,y+1,StudioPalette.ROW);
        if(diagram==null) diagram=new ShotDiagram(p,view,left,top,width,height);
        ShotDiagram d=diagram;
        StudioViewport viewport=createViewport();
        double sx=mc.displayWidth/(double)this.width,sy=mc.displayHeight/(double)this.height;
        GL11.glPushAttrib(GL11.GL_SCISSOR_BIT | GL11.GL_ENABLE_BIT);
        GL11.glEnable(GL11.GL_SCISSOR_TEST);
        GL11.glScissor((int)((viewport.x+left*viewport.scale)*sx),(int)(mc.displayHeight-(viewport.y+(top+height)*viewport.scale)*sy),
                Math.max(0,(int)(width*viewport.scale*sx)),Math.max(0,(int)(height*viewport.scale*sy)));
        GL11.glDisable(GL11.GL_TEXTURE_2D); GL11.glLineWidth(2);
        try {
            Tessellator t=Tessellator.instance;
            t.startDrawing(GL11.GL_LINE_STRIP); t.setColorOpaque_I(ACCENT&0xffffff);
            for(AutomatedShot.Frame f:p.frames) t.addVertex(d.x(f),d.y(f),0); t.draw();
            t.startDrawing(GL11.GL_LINE_STRIP); t.setColorOpaque_I(ACTION & 0xffffff);
            for(AutomatedShot.Frame f:p.frames) t.addVertex(d.targetX(f),d.targetY(f),0); t.draw();
            GL11.glEnable(GL11.GL_TEXTURE_2D);
            for(int i=0;i<p.handles.size();i++) if(i!=selectedPoint) drawHandle(p,i,false);
            drawHandle(p,selectedPoint,true);
        } finally { GL11.glLineWidth(1); GL11.glPopAttrib(); GL11.glColor4f(1,1,1,1); }
    }
    private void drawHandle(AutomatedShot.Plan plan,int index,boolean selected) {
        AutomatedShot.Frame f=plan.handles.get(index);
        int x=(int)Math.round(diagram.x(f)),y=(int)Math.round(diagram.y(f)),size=selected?5:4;
        int color=selected?StudioPalette.PLAYHEAD:index==0?ACTION:index==plan.handles.size()-1?TimelineGraphics.RANGE:ACCENT;
        drawRect(x-size-1,y-size-1,x+size+2,y+size+2,INSET);
        drawRect(x-size,y-size,x+size+1,y+size+1,color);
        String caption = Integer.toString(index + 1);
        drawRect(x + 7, y - 6, x + 12 + fontRendererObj.getStringWidth(caption), y + 6, INSET);
        label(caption, x + 9, y - 4, color);
    }
    @Override protected void clicked(int x,int y,int button) {
        if(button==0 && !firstPerson && overview!=null && proposal!=null && generated.equals(signature())) {
            int point=overview.pick(proposal,x,y);
            if(point>=0) { selectedPoint=point; return; }
        }
        if(firstPerson || button!=0 || diagram==null || proposal==null || !generated.equals(signature()) || !hit(x,y,diagram.left,diagram.top,diagram.width,diagram.height)) return;
        int picked=diagram.pick(proposal,x,y,selectedPoint);
        if(picked<0) return;
        selectedPoint=picked; draggingPoint=picked; dragStartCurve=curve; dragHandle=proposal.handles.get(picked); dragX=x; dragY=y;
    }
    @Override protected void dragged(int x,int y,int button) {
        if(button!=0 || draggingPoint<0 || diagram==null) return;
        x=Math.max(diagram.left+8,Math.min(diagram.left+diagram.width-8,x));
        y=Math.max(diagram.top+8,Math.min(diagram.top+diagram.height-8,y));
        ShotCurve previous=curve; AutomatedShot.Plan previousPlan=proposal;
        try {
            ShotCurve next=diagram.drag(dragStartCurve,draggingPoint,dragHandle,space,x-dragX,y-dragY);
            if(sameCurve(curve,next)) return;
            curve=next; curveRevision++;
            refreshDraft(); message="";
        } catch(IllegalArgumentException | IllegalStateException error) {
            curve=previous; proposal=previousPlan; generated=signature(); draftError=""; message=error.getMessage();
        }
        observed=signature();
    }
    @Override protected void released(int x,int y,int button) { if(button==0) cancelledDrag(); }
    @Override protected void cancelledDrag() {
        // Store one before-state per gesture, even if resize or another control ends the drag.
        if(dragStartCurve!=null && !sameCurve(curve,dragStartCurve)) rememberCurve(new CurveState(dragStartCurve,draggingPoint));
        draggingPoint=-1; dragStartCurve=null; dragHandle=null;
    }
    private static final class CurveState {
        final ShotCurve curve; final int selected;
        CurveState(ShotCurve curve,int selected) { this.curve=curve; this.selected=selected; }
    }
    private static boolean sameCurve(ShotCurve a,ShotCurve b) {
        if(a.points.size()!=b.points.size()) return false;
        for(int i=0;i<a.points.size();i++) {
            ShotCurve.Point x=a.points.get(i),y=b.points.get(i);
            if(x.t!=y.t || x.x!=y.x || x.y!=y.y || x.z!=y.z) return false;
        }
        return true;
    }
    private void rememberCurve(CurveState state) {
        pushCurve(undoCurves,state); redoCurves.clear();
    }
    private static void pushCurve(Deque<CurveState> history,CurveState state) {
        history.addLast(state);
        if(history.size()>HISTORY_LIMIT) history.removeFirst();
    }
    private void editCurve(ShotCurve next,int selected) {
        cancelledDrag();
        if(!sameCurve(curve,next)) { rememberCurve(new CurveState(curve,selectedPoint)); curve=next; curveRevision++; }
        selectedPoint=selected;
    }
    private void restoreCurve(boolean redo) {
        cancelledDrag();
        Deque<CurveState> from=redo?redoCurves:undoCurves,to=redo?undoCurves:redoCurves;
        if(from.isEmpty()) return;
        pushCurve(to,new CurveState(curve,selectedPoint));
        CurveState state=from.removeLast(); curve=state.curve; selectedPoint=state.selected; curveRevision++;
        proposal=null; draftError=""; message="";
        // Refresh immediately without refitting the diagram or changing other shot fields.
        observed=signature(); changedAt=0;
        pollDraft();
    }
    boolean historyKey(int key,boolean control,boolean shift) {
        if(!control || key!=Keyboard.KEY_Z && key!=Keyboard.KEY_Y) return false;
        attempt(() -> restoreCurve(key==Keyboard.KEY_Y || shift)); return true;
    }
    @Override protected void keyTyped(char character,int key) {
        if(historyKey(key,isCtrlKeyDown(),isShiftKeyDown())) return;
        super.keyTyped(character,key);
    }
    @Override protected void activate(int id) {
        if(id==99) { escape(); return; }
        if(id==28) {
            firstPerson=true; targets=ShotTargets.players(mc,replay.getCameraEntity()); target=targets.isEmpty()?-1:0;
            discardTargetDraft(); initGui();
        } else if(id==29) {
            if(firstPerson || target<0) throw new IllegalArgumentException("Pick a loaded vehicle for the cockpit preset.");
            double[] cockpit=ShotTargets.cockpit(mc,targets.get(target).id);
            activate(24);
            d0.setText(exact(cockpit[0])); d1.setText(d0.getText()); h0.setText(exact(cockpit[1])); h1.setText(h0.getText());
            a0.setText(exact(cockpit[2])); a1.setText(a0.getText()); focus.setText(exact(cockpit[3])); lookPitch.setText(exact(cockpit[4]));
            r0.setText("0"); r1.setText("0"); motion=true; followYaw=followPitch=followRoll=true; initGui();
        } else if(id>=1 && id<=3 || id==24) {
            if(firstPerson) { firstPerson=false; targets=null; target=-1; discardTargetDraft(); }
            boolean wasMounted=kind==AutomatedShot.Kind.MOUNTED;
            kind=id==24?AutomatedShot.Kind.MOUNTED:AutomatedShot.Kind.values()[id-1];
            d0.setText(kind==AutomatedShot.Kind.FLY_BY?"12":"24"); d1.setText(d0.getText());
            a0.setText(kind==AutomatedShot.Kind.FLY_BY?"-50":"180"); a1.setText(kind==AutomatedShot.Kind.FLY_BY?"50":kind==AutomatedShot.Kind.ORBIT?"360":"180");
            if(kind==AutomatedShot.Kind.MOUNTED) {
                d0.setText("8"); d1.setText("8"); h0.setText("1"); h1.setText("1");
                a0.setText("0"); a1.setText("0"); focus.setText("0"); space=AutomatedShot.Space.VEHICLE;
            } else if(wasMounted) { h0.setText("10"); h1.setText("10"); focus.setText("2"); }
            initGui();
        } else if(id==4) { long end=StudioTime.parse(in.getText())+StudioTime.parse(duration.getText()); if(end>replay.getReplayDuration()) throw new IllegalArgumentException("Not enough recording for 1x action. Choose an earlier Replay In or shorter duration."); out.setText(StudioTime.format(end)); }
        else if(id==5) out.setText(in.getText());
        else if(id==6) output.setText(StudioTime.format(parent.automaticShotStart()));
        else if(id==7 || id==8) {
            if(id==8) { List<ShotTargets.Target> candidates=firstPerson?ShotTargets.players(mc,replay.getCameraEntity()):ShotTargets.collect(mc,replay.getCameraEntity()); int picked=ShotTargets.aimed(candidates,replay.getCameraEntity()); if(firstPerson && picked<0 && !candidates.isEmpty()) picked=0; if(picked<0) throw new IllegalArgumentException("No target is aimed at or within 12 blocks. Move to a time with the target, then try again."); targets=candidates; target=picked; }
            else { if(targets.isEmpty()) throw new IllegalStateException("No targets are available here. Move the replay to a time with the player or vehicle, then reopen Auto shots."); target=target+1>=targets.size()?(firstPerson?0:-1):target+1; }
            discardTargetDraft();
            AutomatedShot.Pose p=target<0?pointAhead(replay.getCameraEntity()):targets.get(target).pose;
            px.setText(num(p.x)); py.setText(num(p.y)); pz.setText(num(p.z)); initGui();
        } else if(id==9) { motion=!motion; discardTargetDraft(); initGui(); }
        else if(id==10) { easing=AutomatedShot.Ease.values()[(easing.ordinal()+1)%AutomatedShot.Ease.values().length]; initGui(); }
        else if(id==11) { draftError=""; refreshDraft(); }
        else if(id==14) { space=space==AutomatedShot.Space.VEHICLE?AutomatedShot.Space.WORLD:AutomatedShot.Space.VEHICLE; initGui(); }
        else if(id==15) { view=view==ShotDiagram.View.TOP?ShotDiagram.View.SIDE:ShotDiagram.View.TOP; initGui(); }
        else if(id==16) { editCurve(ShotCurve.flat(),0); diagram=null; }
        else if(id==17) diagram=null;
        else if(id==18 || id==19) selectedPoint=(selectedPoint+(id==18?curve.points.size()-1:1))%curve.points.size();
        else if(id==20) editCurve(curve.addAfter(selectedPoint),selectedPoint+1);
        else if(id==21) editCurve(curve.remove(selectedPoint),selectedPoint-1);
        else if(id==22 || id==23) restoreCurve(id==23);
        else if(id>=25 && id<=27) {
            if(id==25) followYaw=!followYaw; else if(id==26) followPitch=!followPitch; else followRoll=!followRoll;
            initGui();
        }
        else if(id==12 || id==13) {
            if(proposal==null || !generated.equals(signature())) throw new IllegalStateException("Wait for the updated shot draft.");
            AutomatedShot.place(ReplayModSimplePathing.instance.getCurrentTimeline(),proposal,recipe(),editing);
            parent.timingApplied(proposal.start(),proposal.end(),id==13);
        }
    }
    @Override protected void escape() { mc.displayGuiScreen(parent); }
    @Override public void onGuiClosed() { if(loading!=null) { loading.cancel(true); loading=null; } super.onGuiClosed(); }
}
