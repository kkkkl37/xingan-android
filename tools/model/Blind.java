import cn.xingan.walk.*;
import kotlin.Pair;
import java.util.*;
import java.io.*;
public class Blind {
 static List<Pair<String,Float>> parse(String data){
    List<Pair<String,Float>> scores=new ArrayList<>();
    for(String s:data.split("\t")){
      var t=s.split("=");
      scores.add(new Pair<>(t[0],Float.valueOf(t[1])));
    }
    return scores;
 }
 public static void main(String[] args)throws Exception{
  var c=Campus.INSTANCE;
  try(var reader=new BufferedReader(new FileReader("blind.txt"))){
    while(true){
      var raw=reader.readLine();if(raw==null)break;
      var row=raw.split("\\|");
      var g=new int[64*112];var bytes=HexFormat.of().parseHex(row[2]);
      for(int i=0;i<g.length;i++)g[i]=bytes[i]&255;
      var region=parse(row[3]);var full=parse(row[4]);
      var old=Steps.INSTANCE.find(g);
      boolean r=c.validSteps(region,Review.INSTANCE.railScore(region)>=.085f);
      boolean f=c.validSteps(full,Review.INSTANCE.railScore(full)>=.085f);
      System.out.printf("%s %s %d %d %d %.3f %.3f %s %s%n",row[0],row[1],old!=null?1:0,c.stairCue(g,old,region,old!=null||c.custom(region,"stairs")>=.27f ? full : Collections.emptyList())!=null?1:0,c.stairCue(g,old,region,full)!=null?1:0,c.custom(region,"stairs"),c.custom(full,"stairs"),region.get(0).getFirst().replace(" ","_"),full.get(0).getFirst().replace(" ","_"));
    }
  }
 }
}
