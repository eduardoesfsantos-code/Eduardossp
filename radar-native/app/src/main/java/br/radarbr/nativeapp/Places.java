package br.radarbr.nativeapp;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import android.location.Address;
import android.location.Geocoder;
import org.json.*;
import java.net.*;
import java.io.*;
import java.util.*;
final class Places extends SQLiteOpenHelper {
 static final class Place {
  final String title,detail; final double lat,lon;
  Place(String title,String detail,double lat,double lon){this.title=title;this.detail=detail;this.lat=lat;this.lon=lon;}
 }
 Places(Context c){super(c,"radar_native.db",null,1);}
 public void onCreate(SQLiteDatabase db){db.execSQL("CREATE TABLE history(id INTEGER PRIMARY KEY, title TEXT NOT NULL, detail TEXT NOT NULL, lat REAL NOT NULL, lon REAL NOT NULL, used INTEGER NOT NULL, UNIQUE(title,detail,lat,lon))"); db.execSQL("CREATE TABLE queries(q TEXT PRIMARY KEY, used INTEGER NOT NULL)");}
 public void onUpgrade(SQLiteDatabase d,int a,int b){}
 void save(Place p){ContentValues v=new ContentValues();v.put("title",p.title);v.put("detail",p.detail);v.put("lat",p.lat);v.put("lon",p.lon);v.put("used",System.currentTimeMillis());getWritableDatabase().insertWithOnConflict("history",null,v,SQLiteDatabase.CONFLICT_REPLACE);}
 void saveQuery(String s){if(s.trim().length()<3)return; ContentValues v=new ContentValues();v.put("q",s.trim());v.put("used",System.currentTimeMillis());getWritableDatabase().insertWithOnConflict("queries",null,v,SQLiteDatabase.CONFLICT_REPLACE);}
 List<String> queries(){List<String> out=new ArrayList<>();try(Cursor c=getReadableDatabase().rawQuery("SELECT q FROM queries ORDER BY used DESC LIMIT 12",null)){while(c.moveToNext())out.add(c.getString(0));}return out;}
 List<Place> recent(String q){List<Place> out=new ArrayList<>();String s="%"+q.trim()+"%";try(Cursor c=getReadableDatabase().rawQuery("SELECT title,detail,lat,lon FROM history WHERE title LIKE ? OR detail LIKE ? ORDER BY used DESC LIMIT 25",new String[]{s,s})){while(c.moveToNext())out.add(new Place(c.getString(0),c.getString(1),c.getDouble(2),c.getDouble(3)));}return out;}
 void clear(){getWritableDatabase().delete("history",null,null);getWritableDatabase().delete("queries",null,null);}
 static String get(String url)throws Exception{HttpURLConnection c=(HttpURLConnection)new URL(url).openConnection();c.setConnectTimeout(8000);c.setReadTimeout(12000);c.setRequestProperty("User-Agent","RadarBRNative/3.0 prototype");c.setRequestProperty("Accept-Language","pt-BR");try{if(c.getResponseCode()!=200)throw new IOException("HTTP "+c.getResponseCode());try(InputStream in=c.getInputStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){byte[] b=new byte[8192];int n;while((n=in.read(b))!=-1){out.write(b,0,n);if(out.size()>25_000_000)throw new IOException("Resposta muito grande");}return out.toString("UTF-8");}}finally{c.disconnect();}}
 static String join(String... v){LinkedHashSet<String> a=new LinkedHashSet<>();for(String s:v)if(s!=null&&!s.trim().isEmpty())a.add(s.trim());return String.join(", ",a);}
 static List<Place> search(Context ctx,String q,Double lat,Double lon)throws Exception{
  List<Place> out=new ArrayList<>();Exception first=null;
  try{String u="https://photon.komoot.io/api/?q="+URLEncoder.encode(q,"UTF-8")+"&limit=12&countrycode=BR";if(lat!=null&&lon!=null)u+="&lat="+lat+"&lon="+lon+"&zoom=11";JSONArray a=new JSONObject(get(u)).getJSONArray("features");for(int i=0;i<a.length();i++){JSONObject f=a.getJSONObject(i),p=f.getJSONObject("properties");String country=p.optString("countrycode","");if(!country.isEmpty()&&!country.equalsIgnoreCase("BR"))continue;JSONArray xy=f.getJSONObject("geometry").getJSONArray("coordinates");String title=join(p.optString("name", ""),p.optString("street",""),p.optString("housenumber",""));if(title.isEmpty())title=join(p.optString("city",""),p.optString("district",""));if(!title.isEmpty())out.add(new Place(title,join(p.optString("district",""),p.optString("city",""),p.optString("county",""),p.optString("state",""),p.optString("postcode","")),xy.getDouble(1),xy.getDouble(0)));}}catch(Exception e){first=e;}
  if(!out.isEmpty())return out;
  try{if(Geocoder.isPresent()){Geocoder g=new Geocoder(ctx,new Locale("pt","BR"));List<Address> list=g.getFromLocationName(q+", Brasil",12,-34,-74,6,-32);if(list!=null)for(Address a:list){if(!a.hasLatitude()||!a.hasLongitude()||!"BR".equalsIgnoreCase(a.getCountryCode()))continue;String title=join(a.getThoroughfare(),a.getSubThoroughfare());if(title.isEmpty())title=a.getFeatureName();if(title!=null&&!title.isEmpty())out.add(new Place(title,join(a.getSubLocality(),a.getLocality(),a.getSubAdminArea(),a.getAdminArea(),a.getPostalCode()),a.getLatitude(),a.getLongitude()));}}else if(first!=null)throw first;}catch(Exception e){if(first!=null)throw first;throw e;}
  if(out.isEmpty()&&first!=null)throw first;return out;
 }
}