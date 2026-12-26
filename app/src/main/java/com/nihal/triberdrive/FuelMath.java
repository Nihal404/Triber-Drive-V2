package com.nihal.triberdrive;

import java.util.List;

/** Pure Java full-to-full fuel accounting. No GPS distance assumptions. */
public final class FuelMath {
    public static final class Fill {
        public final double odometer,litres,rupees;
        public final boolean full;
        public Fill(double odometer,double litres,double rupees,boolean full){
            if(!valid(odometer,litres,rupees))throw new IllegalArgumentException("Invalid fuel entry");
            this.odometer=odometer;this.litres=litres;this.rupees=rupees;this.full=full;
        }
    }
    public static final class Result {
        public final double distanceKm,litresConsumed,rupeesSpent,kmPerLitre,rupeesPerKm;
        Result(double d,double l,double r){distanceKm=d;litresConsumed=l;rupeesSpent=r;kmPerLitre=d/l;rupeesPerKm=r/d;}
    }
    public static boolean valid(double odo,double litres,double rupees){
        return finite(odo)&&finite(litres)&&finite(rupees)&&odo>=0&&odo<=10000000&&litres>0&&litres<=200&&rupees>=0&&rupees<=100000;
    }
    private static boolean finite(double x){return !Double.isNaN(x)&&!Double.isInfinite(x);}
    /** Rows in chronological order. Sum every partial fill and final full fill after the starting full tank.
     * No result before two full-tank marks, or with negative/zero distance. Never estimates current tank level. */
    public static Result latest(List<Fill> rows){
        int end=-1,start=-1;
        for(int i=0;i<rows.size();i++)if(rows.get(i).full){start=end;end=i;}
        if(start<0)return null;
        double distance=rows.get(end).odometer-rows.get(start).odometer;
        if(distance<=0)return null;
        double litres=0,cost=0,prev=rows.get(start).odometer;
        for(int i=start+1;i<=end;i++){
            Fill row=rows.get(i);if(row.odometer<prev)return null;
            prev=row.odometer;litres+=row.litres;cost+=row.rupees;
        }
        if(litres<=0)return null;
        return new Result(distance,litres,cost);
    }
    private FuelMath(){}
}
