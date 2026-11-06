package com.replaymod.simplepathing.properties;

import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonWriter;
import com.replaymod.replaystudio.pathing.property.AbstractProperty;
import com.replaymod.replaystudio.pathing.property.PropertyPart;
import java.io.IOException;
import java.util.Collection;
import java.util.Collections;

/** Non-interpolated editor data on the first camera key of an automated shot. */
public final class ShotRecipeProperty extends AbstractProperty<String> {
    public static final ShotRecipeProperty PROPERTY=new ShotRecipeProperty();
    private ShotRecipeProperty() { super("wdgShotRecipe","<internal>",null,""); }
    @Override public Collection<PropertyPart<String>> getParts() { return Collections.emptyList(); }
    @Override public void applyToGame(String value,Object replay) { }
    @Override public void toJson(JsonWriter writer,String value) throws IOException { writer.value(value); }
    @Override public String fromJson(JsonReader reader) throws IOException {
        String value=reader.nextString();
        if(value.length()>65536) throw new IOException("Automated shot settings are too large.");
        return value;
    }
}
