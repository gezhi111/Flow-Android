package cn.flow.app;

import org.json.JSONObject;

public class Escapes {
  public static void main(String[] args) throws Exception {
    String[] cases = {"10.0.0.0/8","/ws/path","a\\/b","quote\"/","//","\\\\//path"};
    for(String s:cases){
      String raw=new JSONObject().put("field",s).toString();
      JSONObject androidStyle = new JSONObject(){
        public String toString(){return raw.replace("/", "\\/");}
      };
      String parsed=new JSONObject(Profile.render(androidStyle)).getString("field");
      if(!parsed.equals(s))throw new AssertionError(s);
    }
    System.out.println("Android JSON/YAML slash escapes passed");
  }
}
