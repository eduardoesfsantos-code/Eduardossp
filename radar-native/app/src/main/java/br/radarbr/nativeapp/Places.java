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
 Places(Context c){super(c,"radar_native.db",null,2);}
 public void onCreate(SQLiteDatabase db){db.execSQL("CREATE TABLE history(id INTEGER PRIMARY KEY, title TEXT NOT NULL, detail TEXT NOT NULL, lat REAL NOT NULL, lon REAL NOT NULL, used INTEGER NOT NULL, UNIQUE(title,detail,lat,lon))"); db.execSQL("CREATE TABLE queries(q TEXT PRIMARY KEY, used INTEGER NOT NULL)");createFavorites(db);}
 void createFavorites(SQLiteDatabase d){d.execSQL("CREATE TABLE IF NOT EXISTS favorites(label TEXT PRIMARY KEY, title TEXT NOT NULL, detail TEXT NOT NULL, lat REAL NOT NULL, lon REAL NOT NULL)");}
 public void onUpgrade(SQLiteDatabase d,int a,int b){if(a<2)createFavorites(d);}
 static final class Favorite {final String label;final Place place;Favorite(String l,Place p){label=l;place=p;}}
 List<Favorite> favorites(){List<Favorite> list=new ArrayList<>();try(Cursor c=getReadableDatabase().rawQuery("SELECT label,title,detail,lat,lon FROM favorites ORDER BY label",null)){while(c.moveToNext())list.add(new Favorite(c.getString(0),new Place(c.getString(1),c.getString(2),c.getDouble(3),c.getDouble(4))));}return list;}
 void favorite(String label,Place p){ContentValues v=new ContentValues();v.put("label",label);v.put("title",p.title);v.put("detail",p.detail);v.put("lat",p.lat);v.put("lon",p.lon);getWritableDatabase().insertWithOnConflict("favorites",null,v,SQLiteDatabase.CONFLICT_REPLACE);}
 void removeFavorite(String label){getWritableDatabase().delete("favorites","label=?",new String[]{label});}
 void remove(Place p){getWritableDatabase().delete("history","title=? AND detail=? AND lat=? AND lon=?",new String[]{p.title,p.detail,String.valueOf(p.lat),String.valueOf(p.lon)});}
 void removeQuery(String q){getWritableDatabase().delete("queries","q=?",new String[]{q});}

 void save(Place p){ContentValues v=new ContentValues();v.put("title",p.title);v.put("detail",p.detail);v.put("lat",p.lat);v.put("lon",p.lon);v.put("used",System.currentTimeMillis());getWritableDatabase().insertWithOnConflict("history",null,v,SQLiteDatabase.CONFLICT_REPLACE);}
 void saveQuery(String s){if(s.trim().length()<3)return; ContentValues v=new ContentValues();v.put("q",s.trim());v.put("used",System.currentTimeMillis());getWritableDatabase().insertWithOnConflict("queries",null,v,SQLiteDatabase.CONFLICT_REPLACE);}
 List<String> queries(){List<String> out=new ArrayList<>();try(Cursor c=getReadableDatabase().rawQuery("SELECT q FROM queries ORDER BY used DESC LIMIT 12",null)){while(c.moveToNext())out.add(c.getString(0));}return out;}
 List<Place> recent(String q){List<Place> out=new ArrayList<>();String term=normalize(q);try(Cursor c=getReadableDatabase().rawQuery("SELECT title,detail,lat,lon FROM history ORDER BY used DESC LIMIT 200",null)){while(c.moveToNext()&&out.size()<25){if(normalize(c.getString(0)+" "+c.getString(1)).contains(term))out.add(new Place(c.getString(0),c.getString(1),c.getDouble(2),c.getDouble(3)));}}return out;}
 void clear(){getWritableDatabase().delete("history",null,null);getWritableDatabase().delete("queries",null,null);}
 static String normalize(String s){return java.text.Normalizer.normalize(s,java.text.Normalizer.Form.NFD).replaceAll("\\p{M}","").toLowerCase(Locale.ROOT).trim();}
 static String get(String url)throws Exception{HttpURLConnection c=(HttpURLConnection)new URL(url).openConnection();c.setConnectTimeout(8000);c.setReadTimeout(12000);c.setRequestProperty("User-Agent","RadarBRNative/3.0 prototype");c.setRequestProperty("Accept-Language","pt-BR");try{if(c.getResponseCode()!=200)throw new IOException("HTTP "+c.getResponseCode());try(InputStream in=c.getInputStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){byte[] b=new byte[8192];int n;while((n=in.read(b))!=-1){out.write(b,0,n);if(out.size()>25_000_000)throw new IOException("Resposta muito grande");}return out.toString("UTF-8");}}finally{c.disconnect();}}
 static String join(String... v){LinkedHashSet<String> a=new LinkedHashSet<>();for(String s:v)if(s!=null&&!s.trim().isEmpty())a.add(s.trim());return String.join(", ",a);}
 static List<Place> photon(String q,Double lat,Double lon,boolean filter)throws Exception{
  String u="https://photon.komoot.io/api/?q="+URLEncoder.encode(q,"UTF-8")+"&limit=15"+(filter?"&countrycode=BR":"");
  if(lat!=null&&lon!=null)u+="&lat="+lat+"&lon="+lon+"&zoom=10&location_bias_scale=0.25";
  List<Place> out=new ArrayList<>();JSONArray a=new JSONObject(get(u)).getJSONArray("features");
  for(int i=0;i<a.length();i++){JSONObject f=a.getJSONObject(i),p=f.getJSONObject("properties");String country=p.optString("countrycode","");if(!country.isEmpty()&&!country.equalsIgnoreCase("BR"))continue;
   JSONObject geometry=f.optJSONObject("geometry");if(geometry==null||!"Point".equals(geometry.optString("type")))continue;JSONArray xy=geometry.getJSONArray("coordinates");double x=xy.getDouble(0),y=xy.getDouble(1);if(x< -74||x> -32||y< -34||y>6)continue;
   String street=p.optString("street",""),name=p.optString("name",""),number=p.optString("housenumber","");String title=join(street.isEmpty()?name:street,number);if(title.isEmpty())title=join(p.optString("city",""),p.optString("district",""));if(!title.isEmpty())out.add(new Place(title,join(p.optString("district",""),p.optString("locality",""),p.optString("city",""),p.optString("county",""),p.optString("state",""),p.optString("postcode","")),y,x));}
  return out;
 }
 static List<Place> search(Context ctx,String q,Double lat,Double lon)throws Exception{
  List<Place> out=new ArrayList<>();Exception first=null;boolean response=false;
  String query=q.trim();
  if(query.matches("[0-9]{5}-?[0-9]{3}")){try{JSONObject cep=new JSONObject(get("https://viacep.com.br/ws/"+query.replace("-","")+"/json/"));if(!cep.optBoolean("erro",false)){String expanded=join(cep.optString("logradouro",""),cep.optString("bairro",""),cep.optString("localidade",""),cep.optString("uf",""));if(!expanded.isEmpty())query=expanded;}}catch(Exception ignored){}}
  try{out=photon(query,lat,lon,true);response=true;}catch(Exception e){first=e;}
  if(out.isEmpty()){try{out=photon(query+", Brasil",lat,lon,false);response=true;}catch(Exception e){if(first==null)first=e;}}
  if(out.isEmpty())try{if(Geocoder.isPresent()){Geocoder g=new Geocoder(ctx,new Locale("pt","BR"));List<Address> list=g.getFromLocationName(query+", Brasil",15,-34,-74,6,-32);response=true;if(list!=null)for(Address a:list){if(!a.hasLatitude()||!a.hasLongitude()||!"BR".equalsIgnoreCase(a.getCountryCode()))continue;String title=join(a.getThoroughfare(),a.getSubThoroughfare());if(title.isEmpty())title=a.getFeatureName();if(title!=null&&!title.isEmpty())out.add(new Place(title,join(a.getSubLocality(),a.getLocality(),a.getSubAdminArea(),a.getAdminArea(),a.getPostalCode()),a.getLatitude(),a.getLongitude()));}}}catch(Exception e){if(first==null)first=e;}
  if(!response&&out.isEmpty()&&first!=null)throw first;
  LinkedHashMap<String,Place> unique=new LinkedHashMap<>();for(Place p:out)unique.putIfAbsent(normalize(p.title+" "+p.detail)+" "+Math.round(p.lat*10000)+" "+Math.round(p.lon*10000),p);return new ArrayList<>(unique.values());
 }
}