package com.nihal.triberdrive;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import java.util.ArrayList;
import java.util.List;

final class FuelStore extends SQLiteOpenHelper {
    static final class Entry {
        long id,time;double odometer,litres,rupees;boolean full;
        Double lat,lon;String place;
        FuelMath.Fill math(){return new FuelMath.Fill(odometer,litres,rupees,full);}
    }
    FuelStore(Context c){super(c,"fuel_v2.db",null,1);}
    @Override public void onCreate(SQLiteDatabase db){
        db.execSQL("CREATE TABLE fills (id INTEGER PRIMARY KEY AUTOINCREMENT, ts INTEGER NOT NULL, odo REAL NOT NULL, litres REAL NOT NULL, rupees REAL NOT NULL, full INTEGER NOT NULL, lat REAL, lon REAL, place TEXT NOT NULL DEFAULT '')");
        db.execSQL("CREATE INDEX fills_full_id ON fills(full,id)");
    }
    @Override public void onUpgrade(SQLiteDatabase d,int old,int ver){}
    private static Entry from(Cursor c){
        Entry e=new Entry();e.id=c.getLong(0);e.time=c.getLong(1);e.odometer=c.getDouble(2);e.litres=c.getDouble(3);e.rupees=c.getDouble(4);e.full=c.getInt(5)!=0;
        e.lat=c.isNull(6)?null:c.getDouble(6);e.lon=c.isNull(7)?null:c.getDouble(7);e.place=c.getString(8);return e;
    }
    private static final String COLS="id,ts,odo,litres,rupees,full,lat,lon,place";
    Entry latest(){
        try(Cursor c=getReadableDatabase().rawQuery("SELECT "+COLS+" FROM fills ORDER BY id DESC LIMIT 1",null)){return c.moveToFirst()?from(c):null;}
    }
    List<Entry> recent(int limit){
        ArrayList<Entry> out=new ArrayList<>();
        try(Cursor c=getReadableDatabase().rawQuery("SELECT "+COLS+" FROM fills ORDER BY id DESC LIMIT ?",new String[]{String.valueOf(limit)})){while(c.moveToNext())out.add(from(c));}
        return out;
    }
    long insert(Entry e){
        if(!FuelMath.valid(e.odometer,e.litres,e.rupees))throw new IllegalArgumentException("Invalid fill");
        SQLiteDatabase db=getWritableDatabase();db.beginTransaction();
        try{
            Entry previous=latest();if(previous!=null&&e.odometer<previous.odometer)throw new IllegalArgumentException("Odometer must not decrease");
            ContentValues v=new ContentValues();v.put("ts",e.time);v.put("odo",e.odometer);v.put("litres",e.litres);v.put("rupees",e.rupees);v.put("full",e.full?1:0);
            if(e.lat!=null&&e.lon!=null){v.put("lat",e.lat);v.put("lon",e.lon);}v.put("place",e.place==null?"":e.place);
            long id=db.insertOrThrow("fills",null,v);db.setTransactionSuccessful();return id;
        }finally{db.endTransaction();}
    }
    void delete(long id){getWritableDatabase().delete("fills","id=?",new String[]{Long.toString(id)});}
    void setPlace(long id,String place){ContentValues v=new ContentValues();v.put("place",place);getWritableDatabase().update("fills",v,"id=? AND (place IS NULL OR place='')",new String[]{Long.toString(id)});}
    FuelMath.Result mileage(){
        long start=-1,end=-1;
        try(Cursor c=getReadableDatabase().rawQuery("SELECT id FROM fills WHERE full=1 ORDER BY id DESC LIMIT 2",null)){if(c.moveToFirst())end=c.getLong(0);if(c.moveToNext())start=c.getLong(0);}
        if(start<0)return null;
        ArrayList<FuelMath.Fill> window=new ArrayList<>();
        try(Cursor c=getReadableDatabase().rawQuery("SELECT "+COLS+" FROM fills WHERE id>=? AND id<=? ORDER BY id",new String[]{Long.toString(start),Long.toString(end)})){while(c.moveToNext())window.add(from(c).math());}
        return FuelMath.latest(window);
    }
    void exportCsv(java.io.Writer out)throws java.io.IOException{
        out.write("timestamp,odometer_km,litres,rupees,full_tank,latitude,longitude,place\r\n");
        try(Cursor c=getReadableDatabase().rawQuery("SELECT "+COLS+" FROM fills ORDER BY id",null)){
            java.text.SimpleDateFormat dt=new java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssZ",java.util.Locale.US);
            while(c.moveToNext()){
                Entry e=from(c);
                String place=e.place==null?"":e.place.replace("\r"," ").replace("\n"," ");
                if(place.matches("^[=+@-].*"))place="'"+place;
                out.write(dt.format(new java.util.Date(e.time))+","+e.odometer+","+e.litres+","+e.rupees+","+(e.full?"yes":"no")+","+(e.lat==null?"":e.lat)+","+(e.lon==null?"":e.lon)+",\""+place.replace("\"","\"\"")+"\"\r\n");
            }
        }
    }
}
