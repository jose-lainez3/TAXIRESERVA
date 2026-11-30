package com.taxisurfcity.agenda;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.provider.CalendarContract;
import android.provider.CalendarContract.*;
import android.speech.RecognizerIntent;
import android.text.InputType;
import android.view.View;
import android.widget.*;
import org.json.JSONObject;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.net.*;
import java.io.*;
import java.nio.charset.StandardCharsets;

@android.annotation.SuppressLint("MissingPermission")
public class MainActivity extends Activity {
    private static final int GREEN=0xff1b382f, GOLD=0xffedc16b, BG=0xff10241f, INK=0xfff5f8f6, MUTED=0xffb8cec5, CARD=0xff243e35;
    private static final int PERMS=71, VOICE=72;
    private static final String PREFIX="Viaje | ";
    private final ZoneId zone=ZoneId.of("America/El_Salvador");
    private final DateTimeFormatter display=DateTimeFormatter.ofPattern("EEE d MMM · HH:mm",new Locale("es","SV"));
    private LinearLayout root, body, agenda, homeAgenda, tripAgenda, nav;
    private ScrollView scroll;
    private final LinearLayout[] pages=new LinearLayout[5];
    private final LinearLayout[] tabs=new LinearLayout[5];
    private final TextView[] tabLabels=new TextView[5];
    private final Symbol[] tabIcons=new Symbol[5];
    private TextView countToday, countPending, incomeToday;
    private int currentPage=0;
    private TextView status, startLabel, endLabel;
    private Spinner calendars;
    private EditText origin,destination,passengers,price,notes,prompt;
    private LocalDateTime start,end;
    private final ArrayList<Cal> choices=new ArrayList<>();
    private boolean loadingCalendars=false, busy=false;
    private long selected=-1;
    private SharedPreferences prefs;
    private static class Cal { final long id; final String label; Cal(long id,String label){this.id=id;this.label=label;} public String toString(){return label;} }
    private static class Event { long id,begin,end; String title,location,description; boolean allDay; }
    @Override public void onCreate(Bundle b){ super.onCreate(b); prefs=getSharedPreferences("agenda",MODE_PRIVATE); selected=prefs.getLong("calendar",-1); start=LocalDateTime.now(zone).plusHours(1).withMinute(0).withSecond(0).withNano(0);end=start.plusHours(1); build(); }
    @Override protected void onResume(){ super.onResume(); if(calendars!=null&&hasPerms()) loadCalendars(); }
    private int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
    private GradientDrawable bg(int color,int radius){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));return d;}
    private LinearLayout vertical(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.VERTICAL);return l;}
    private void add(LinearLayout parent,View v){LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);p.bottomMargin=dp(8);parent.addView(v,p);}
    private TextView text(String s,int size,int color,boolean bold){TextView t=new TextView(this);t.setText(s);t.setTextSize(size);t.setTextColor(color);if(bold)t.setTypeface(null,Typeface.BOLD);return t;}
    private Button button(String s,int color,int fg,Runnable action){Button b=new Button(this);b.setText(s);b.setAllCaps(false);b.setTextColor(fg);b.setBackground(bg(color,12));b.setMinHeight(dp(48));b.setPadding(dp(12),dp(8),dp(12),dp(8));b.setOnClickListener(v->action.run());return b;}
    private EditText field(String hint,int type){EditText e=new EditText(this);e.setHint(hint);e.setTextColor(INK);e.setHintTextColor(MUTED);e.setTextSize(16);e.setInputType(type);e.setBackground(bg(BG,10));e.setPadding(dp(12),dp(12),dp(12),dp(12));return e;}
    private LinearLayout card(String title){LinearLayout c=vertical();c.setBackground(bg(GREEN,16));c.setPadding(dp(16),dp(16),dp(16),dp(10));add(c,text(title,19,INK,true));add(body,c);return c;}
    private LinearLayout horizontal(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.HORIZONTAL);l.setGravity(android.view.Gravity.CENTER_VERTICAL);return l;}
    private void weight(LinearLayout p,View v){p.addView(v,new LinearLayout.LayoutParams(0,-2,1f));}
    private void center(TextView t){t.setGravity(android.view.Gravity.CENTER);}
    private void space(LinearLayout p,int height){p.addView(new View(this),new LinearLayout.LayoutParams(1,dp(height)));}
    private Symbol symbol(String type,int color,int size){Symbol v=new Symbol(type,color);v.setLayoutParams(new LinearLayout.LayoutParams(dp(size),dp(size)));v.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);return v;}
    private void labelLink(LinearLayout row,String label,Runnable action){TextView t=text(label,14,GOLD,true);t.setGravity(android.view.Gravity.CENTER_VERTICAL|android.view.Gravity.END);t.setMinHeight(dp(44));t.setPadding(dp(6),0,0,0);t.setOnClickListener(v->action.run());row.addView(t);}
    private void metric(LinearLayout row,TextView number,String title){LinearLayout col=vertical();col.setPadding(dp(4),0,dp(4),0);add(col,number);add(col,text(title,13,MUTED,false));weight(row,col);}
    private void build(){
        root=vertical();root.setBackgroundColor(BG);root.setFocusableInTouchMode(true);setContentView(root);
        LinearLayout header=horizontal();header.setPadding(dp(16),dp(12),dp(16),dp(8));header.addView(symbol("car",GOLD,25));
        LinearLayout brand=vertical();brand.setPadding(dp(10),0,0,0);brand.addView(text("Taxi Surf City",19,INK,true));brand.addView(text("Asistente de reservas",13,MUTED,false));weight(header,brand);
        LinearLayout bell=horizontal();bell.setGravity(android.view.Gravity.CENTER);bell.setMinimumWidth(dp(48));bell.setMinimumHeight(dp(48));bell.addView(symbol("bell",INK,22));bell.setContentDescription("Ver próximos viajes y recordatorios");bell.setOnClickListener(v->showPage(1));header.addView(bell);root.addView(header);
        scroll=new ScrollView(this);scroll.setFillViewport(true);scroll.setClipToPadding(false);scroll.setVerticalScrollBarEnabled(false);root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        LinearLayout stack=vertical();stack.setPadding(dp(13),dp(3),dp(13),dp(12));scroll.addView(stack);
        for(int i=0;i<pages.length;i++){pages[i]=vertical();stack.addView(pages[i],new LinearLayout.LayoutParams(-1,-2));}
        body=pages[0];
        LinearLayout summary=vertical();summary.setBackground(bg(GREEN,18));summary.setPadding(dp(13),dp(12),dp(13),dp(10));add(summary,text("Resumen de hoy",14,MUTED,false));LinearLayout metrics=horizontal();metrics.setGravity(android.view.Gravity.TOP);
        countToday=text("—",25,INK,true);countPending=text("—",25,GOLD,true);incomeToday=text("—",25,INK,true);
        metric(metrics,countToday,"Viajes");metric(metrics,countPending,"Pendientes");metric(metrics,incomeToday,"Ingresos previstos");add(summary,metrics);add(body,summary);
        LinearLayout hero=vertical();hero.setGravity(android.view.Gravity.CENTER_HORIZONTAL);hero.setBackground(bg(CARD,18));hero.setPadding(dp(13),dp(16),dp(13),dp(12));hero.addView(symbol("gemini",GOLD,78));space(hero,8);
        TextView title=text("Asistente Gemini",17,INK,true);center(title);add(hero,title);TextView subtitle=text("¿Qué viaje quieres agendar?",14,MUTED,false);center(subtitle);add(hero,subtitle);
        LinearLayout speak=horizontal();speak.setGravity(android.view.Gravity.CENTER);speak.setBackground(bg(GOLD,28));speak.setMinimumHeight(dp(52));speak.addView(symbol("mic",BG,20));TextView speakText=text("Hablar con el asistente",16,BG,true);speakText.setPadding(dp(8),0,0,0);speak.addView(speakText);speak.setContentDescription("Hablar con el asistente Gemini");speak.setOnClickListener(v->openAssistant());add(hero,speak);add(body,hero);
        LinearLayout upcomingHeader=horizontal();TextView upcomingTitle=text("Próximos viajes",17,INK,true);weight(upcomingHeader,upcomingTitle);labelLink(upcomingHeader,"Ver agenda",()->showPage(1));add(body,upcomingHeader);homeAgenda=vertical();add(body,homeAgenda);
        body=pages[1];add(body,text("Agenda",24,INK,true));add(body,text("Todos los eventos del calendario seleccionado durante los próximos 30 días.",14,MUTED,false));add(body,button("Actualizar agenda",GREEN,INK,this::refreshAgenda));agenda=vertical();add(body,agenda);
        body=pages[2];add(body,text("Asistente Gemini",24,INK,true));
        LinearLayout ai=card("Asistente Gemini");add(ai,text("Usa el asistente del celular para crear viajes en el mismo calendario. También puedes interpretar un mensaje aquí si configuras la API opcional.",14,INK,false));add(ai,button("Abrir asistente del celular",GREEN,Color.WHITE,this::openAssistant));add(ai,button("Copiar comando de ejemplo",BG,INK,()->copy("@Google Calendar Crea un evento titulado Viaje | El Tunco → Aeropuerto mañana de 8:00 a 9:00 a. m., zona horaria El Salvador, ubicación El Tunco y descripción: 2 pasajeros, tarifa $35. Confirma el calendario antes de guardarlo.")));prompt=field("Ej.: mañana a las 8 desde El Tunco al aeropuerto, 2 pasajeros, $35",InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_MULTI_LINE);add(ai,prompt);add(ai,button("Dictar mensaje",BG,INK,this::voice));add(ai,button("Interpretar con Gemini API",GOLD,BG,this::interpret));add(ai,button("Configurar API opcional",BG,INK,this::settings));
        body=pages[3];add(body,text("Viajes",24,INK,true));
        LinearLayout form=card("Nuevo viaje");origin=field("Origen",InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);destination=field("Destino",InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);passengers=field("Pasajeros",InputType.TYPE_CLASS_NUMBER);price=field("Tarifa USD (opcional)",InputType.TYPE_CLASS_NUMBER|InputType.TYPE_NUMBER_FLAG_DECIMAL);notes=field("Cliente / observaciones (opcional)",InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_MULTI_LINE);for(EditText e:new EditText[]{origin,destination,passengers,price,notes})add(form,e);startLabel=text("",16,INK,true);endLabel=text("",16,INK,true);add(form,startLabel);add(form,button("Cambiar fecha y hora de salida",BG,INK,()->pick(true)));add(form,endLabel);add(form,button("Cambiar fecha y hora de fin",BG,INK,()->pick(false)));updateTimes();add(form,button("Revisar y guardar viaje",GOLD,BG,this::review));
        add(body,text("Viajes programados",19,INK,true));tripAgenda=vertical();add(body,tripAgenda);
        body=pages[4];add(body,text("Ajustes",24,INK,true));
        LinearLayout connection=card("Calendario conectado");status=text("Autoriza el acceso y selecciona tu calendario.",14,INK,false);add(connection,status);calendars=new Spinner(this);add(connection,calendars);calendars.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener(){public void onNothingSelected(AdapterView<?> p){}public void onItemSelected(AdapterView<?> p,View v,int pos,long id){if(loadingCalendars||pos>=choices.size())return;selected=choices.get(pos).id;prefs.edit().putLong("calendar",selected).apply();refreshAgenda();}});add(connection,button("Conectar / actualizar calendario",GREEN,Color.WHITE,()->{if(hasPerms())loadCalendars();else requestPermissions(new String[]{Manifest.permission.READ_CALENDAR,Manifest.permission.WRITE_CALENDAR},PERMS);}));
        LinearLayout preferences=card("Aplicación");add(preferences,button("Configurar API Gemini opcional",BG,INK,this::settings));add(preferences,button("Ver actualizaciones",BG,INK,()->openUrl("https://github.com/jose-lainez3/TAXIRESERVA/releases")));add(preferences,text("TaxiReserva · "+versionName(),13,MUTED,false));
        View rule=new View(this);rule.setBackgroundColor(0xff365046);LinearLayout.LayoutParams ruleParams=new LinearLayout.LayoutParams(-1,dp(1));ruleParams.setMargins(dp(13),0,dp(13),0);root.addView(rule,ruleParams);
        nav=horizontal();nav.setGravity(android.view.Gravity.CENTER_VERTICAL);nav.setPadding(dp(5),dp(5),dp(5),dp(7));nav.setBackgroundColor(BG);
        String[] labels={"Inicio","Agenda","IA","Viajes","Ajustes"};String[] icons={"home","calendar","spark","car","settings"};
        for(int i=0;i<5;i++){final int target=i;LinearLayout tab=vertical();tab.setGravity(android.view.Gravity.CENTER);tab.setMinimumHeight(dp(56));tabs[i]=tab;tabIcons[i]=symbol(icons[i],MUTED,23);tab.addView(tabIcons[i]);TextView label=text(labels[i],12,MUTED,false);center(label);label.setPadding(0,dp(4),0,0);tabLabels[i]=label;tab.addView(label);tab.setContentDescription(labels[i]);tab.setOnClickListener(v->showPage(target));weight(nav,tab);}
        root.addView(nav);showPage(0);refreshAgenda();
    }
    private String versionName(){try{return getPackageManager().getPackageInfo(getPackageName(),0).versionName;}catch(Exception e){return "";}}
    private void showPage(int page){currentPage=page;for(int i=0;i<pages.length;i++){boolean active=i==page;pages[i].setVisibility(active?View.VISIBLE:View.GONE);tabLabels[i].setTextColor(active?GOLD:MUTED);tabIcons[i].tint=active?GOLD:MUTED;tabIcons[i].invalidate();tabs[i].setSelected(active);}scroll.scrollTo(0,0);if(page==0||page==1||page==3)refreshAgenda();}
    private final class Symbol extends View {
        final String type;int tint;final android.graphics.Paint p=new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        Symbol(String type,int tint){super(MainActivity.this);this.type=type;this.tint=tint;}
        private void line(android.graphics.Canvas c,float... points){android.graphics.Path q=new android.graphics.Path();q.moveTo(points[0],points[1]);for(int i=2;i<points.length;i+=2)q.lineTo(points[i],points[i+1]);c.drawPath(q,p);}
        private void star(android.graphics.Canvas c,int color){p.setColor(color);p.setStyle(android.graphics.Paint.Style.FILL);android.graphics.Path q=new android.graphics.Path();q.moveTo(12,2);q.quadTo(14,10,22,12);q.quadTo(14,14,12,22);q.quadTo(10,14,2,12);q.quadTo(10,10,12,2);c.drawPath(q,p);}
        @Override protected void onDraw(android.graphics.Canvas c){super.onDraw(c);float scale=Math.min(getWidth(),getHeight())/24f;c.save();c.translate((getWidth()-24*scale)/2,(getHeight()-24*scale)/2);c.scale(scale,scale);p.setColor(tint);p.setStyle(android.graphics.Paint.Style.STROKE);p.setStrokeWidth(1.5f);p.setStrokeCap(android.graphics.Paint.Cap.ROUND);p.setStrokeJoin(android.graphics.Paint.Join.ROUND);
            switch(type){
            case "home":line(c,3,10,12,3,21,10,19,10,19,21,14,21,14,14,10,14,10,21,5,21,5,10);break;
            case "calendar":c.drawRoundRect(4,5,20,21,2,2,p);line(c,8,3,8,7);line(c,16,3,16,7);line(c,4,10,20,10);for(int x=8;x<=16;x+=4)for(int y=13;y<=17;y+=4)c.drawPoint(x,y,p);break;
            case "car":c.drawRoundRect(3,10,21,18,2,2,p);line(c,5,10,7,5,17,5,19,10);line(c,5,18,5,21);line(c,19,18,19,21);line(c,6,14,8,14);line(c,16,14,18,14);break;
            case "bell":line(c,4,18,6,15,6,9);c.drawArc(6,3,18,15,180,180,false,p);line(c,18,9,18,15,20,18,4,18);c.drawArc(9,17,15,22,0,180,false,p);break;
            case "mic":c.drawRoundRect(9,3,15,14,3,3,p);c.drawArc(6,6,18,18,0,180,false,p);line(c,6,10,6,12);line(c,18,10,18,12);line(c,12,18,12,22);line(c,9,22,15,22);break;
            case "settings":c.drawCircle(12,12,3,p);android.graphics.Path gear=new android.graphics.Path();for(int i=0;i<32;i++){double a=i*Math.PI/16;float r=(i%4==0||i%4==3)?8:10;float x=12+(float)Math.cos(a)*r,y=12+(float)Math.sin(a)*r;if(i==0)gear.moveTo(x,y);else gear.lineTo(x,y);}gear.close();c.drawPath(gear,p);break;
            case "gemini":p.setStyle(android.graphics.Paint.Style.FILL);p.setColor(0xff2d4848);c.drawCircle(12,12,11,p);p.setColor(0xff39596b);c.drawCircle(12,12,8.5f,p);c.save();c.translate(2,2);c.scale(.8333f,.8333f);p.setShader(new android.graphics.LinearGradient(2,2,22,22,new int[]{0xffc4b5ff,0xff7999ff,0xff4b8be8},null,android.graphics.Shader.TileMode.CLAMP));android.graphics.Path star=new android.graphics.Path();star.moveTo(12,2);star.quadTo(14,10,22,12);star.quadTo(14,14,12,22);star.quadTo(10,14,2,12);star.quadTo(10,10,12,2);c.drawPath(star,p);p.setShader(null);c.restore();break;
            default:star(c,tint);break;
            }c.restore();}
    }
    private boolean hasPerms(){return checkSelfPermission(Manifest.permission.READ_CALENDAR)==PackageManager.PERMISSION_GRANTED&&checkSelfPermission(Manifest.permission.WRITE_CALENDAR)==PackageManager.PERMISSION_GRANTED;}
    @Override public void onRequestPermissionsResult(int r,String[] p,int[] g){super.onRequestPermissionsResult(r,p,g);if(r==PERMS){if(hasPerms())loadCalendars();else toast("Sin permiso no se puede leer ni escribir el calendario.");}}
    private void loadCalendars(){
        if(!hasPerms())return; loadingCalendars=true; choices.clear();
        try(Cursor c=getContentResolver().query(Calendars.CONTENT_URI,new String[]{Calendars._ID,Calendars.CALENDAR_DISPLAY_NAME,Calendars.ACCOUNT_NAME},Calendars.CALENDAR_ACCESS_LEVEL+">=? AND "+Calendars.VISIBLE+"=1",new String[]{String.valueOf(Calendars.CAL_ACCESS_CONTRIBUTOR)},Calendars.CALENDAR_DISPLAY_NAME)){
            if(c!=null)while(c.moveToNext())choices.add(new Cal(c.getLong(0),c.getString(1)+" · "+c.getString(2)));
            ArrayAdapter<Cal> adapter=new ArrayAdapter<>(this,android.R.layout.simple_spinner_dropdown_item,choices);calendars.setAdapter(adapter);int index=-1;for(int i=0;i<choices.size();i++)if(choices.get(i).id==selected)index=i;
            if(choices.isEmpty()){selected=-1;status.setText("No hay calendarios visibles editables. Añade tu cuenta y activa la sincronización en Android.");}
            else {if(index<0){index=0;selected=choices.get(0).id;}prefs.edit().putLong("calendar",selected).apply();calendars.setSelection(index);status.setText("Selecciona el mismo calendario que utiliza Gemini.");}
        }catch(Exception e){selected=-1;status.setText("No se pudo consultar el calendario: "+e.getMessage());}finally{loadingCalendars=false;refreshAgenda();}
    }
    private long millis(LocalDateTime t){return t.atZone(zone).toInstant().toEpochMilli();}
    private String stamp(long t){return display.format(Instant.ofEpochMilli(t).atZone(zone));}
    private void updateTimes(){startLabel.setText("Salida: "+display.format(start));endLabel.setText("Fin: "+display.format(end)+" (El Salvador)");}
    private void pick(boolean isStart){LocalDateTime old=isStart?start:end;new DatePickerDialog(this,(v,y,m,d)->new TimePickerDialog(this,(w,h,min)->{LocalDateTime t=LocalDateTime.of(y,m+1,d,h,min);if(isStart){Duration duration=Duration.between(start,end);start=t;end=t.plus(duration.isNegative()||duration.isZero()?Duration.ofHours(1):duration);}else end=t;updateTimes();},old.getHour(),old.getMinute(),true).show(),old.getYear(),old.getMonthValue()-1,old.getDayOfMonth()).show();}
    private List<Event> events(long from,long to,boolean selectedOnly){ArrayList<Event> result=new ArrayList<>();Uri.Builder b=Instances.CONTENT_URI.buildUpon();ContentUris.appendId(b,from);ContentUris.appendId(b,to);String[] fields={Instances.EVENT_ID,Instances.BEGIN,Instances.END,Instances.TITLE,Instances.EVENT_LOCATION,Instances.DESCRIPTION,Instances.ALL_DAY};String where=Instances.VISIBLE+"=1 AND ("+Instances.STATUS+" IS NULL OR "+Instances.STATUS+"!="+Events.STATUS_CANCELED+")";String[] args=null;if(selectedOnly){where+=" AND "+Instances.CALENDAR_ID+"=?";args=new String[]{Long.toString(selected)};}try(Cursor c=getContentResolver().query(b.build(),fields,where,args,Instances.BEGIN+" ASC")){if(c==null)throw new IllegalStateException("Calendario no disponible");while(c.moveToNext()){Event e=new Event();e.id=c.getLong(0);e.begin=c.getLong(1);e.end=c.getLong(2);e.title=c.getString(3);e.location=c.getString(4);e.description=c.getString(5);e.allDay=c.getInt(6)!=0;result.add(e);}}return result;}
    private boolean isTrip(Event e){return e.title!=null&&e.title.trim().toLowerCase(Locale.ROOT).startsWith("viaje |");}
    private String route(Event e){if(e.title==null)return "Sin título";return isTrip(e)?e.title.substring(e.title.indexOf('|')+1).trim():e.title;}
    private String match(String value,String regex){if(value==null)return "";java.util.regex.Matcher m=java.util.regex.Pattern.compile(regex,java.util.regex.Pattern.CASE_INSENSITIVE).matcher(value);return m.find()?m.group(1):"";}
    private String fare(Event e){return match(e.description,"\\$\\s*(\\d+(?:[.,]\\d{1,2})?)");}
    private String money(java.math.BigDecimal n){return "$"+n.setScale(2,java.math.RoundingMode.HALF_UP).stripTrailingZeros().toPlainString();}
    private String detail(Event e){String passengers=match(e.description,"(?:pasajeros\\s*:\\s*(\\d+))");if(passengers.isEmpty())passengers=match(e.description,"(\\d+)\\s+pasajeros?");String amount=fare(e);String rate=amount.isEmpty()?"Tarifa pendiente":"$"+amount;return (passengers.isEmpty()?"Pasajeros sin indicar":passengers+" pasajeros")+" · "+rate;}
    private void eventRow(LinearLayout parent,Event e,boolean full){LinearLayout item=horizontal();item.setPadding(dp(12),dp(12),dp(12),dp(12));item.setMinimumHeight(dp(76));item.setBackground(bg(GREEN,14));String hour=e.allDay?"Día":DateTimeFormatter.ofPattern("HH:mm").format(Instant.ofEpochMilli(e.begin).atZone(zone));TextView time=text(hour,15,GOLD,true);LinearLayout.LayoutParams tp=new LinearLayout.LayoutParams(-2,-2);tp.rightMargin=dp(10);item.addView(time,tp);LinearLayout info=vertical();info.addView(text(route(e),16,INK,true));LocalDate date=Instant.ofEpochMilli(e.begin).atZone(zone).toLocalDate();String dateText=date.equals(LocalDate.now(zone))?"":DateTimeFormatter.ofPattern("d MMM",new Locale("es","SV")).format(date)+" · ";TextView meta=text(dateText+(isTrip(e)?detail(e):(e.location==null||e.location.isEmpty()?"Evento del calendario":e.location)),13,MUTED,false);meta.setPadding(0,dp(4),0,0);info.addView(meta);if(full&&!isTrip(e)&&e.description!=null&&!e.description.isEmpty())add(info,text(e.description,13,MUTED,false));weight(item,info);TextView arrow=text("›",26,MUTED,false);arrow.setPadding(dp(7),0,0,0);item.addView(arrow);item.setOnClickListener(v->openEvent(e));item.setContentDescription(route(e)+", "+hour+", "+(isTrip(e)?detail(e):"evento"));add(parent,item);}
    private void empty(LinearLayout parent,String msg,boolean connect){LinearLayout item=vertical();item.setBackground(bg(GREEN,14));item.setPadding(dp(14),dp(14),dp(14),dp(10));add(item,text(msg,14,MUTED,false));if(connect)add(item,button("Conectar calendario",GOLD,BG,()->showPage(4)));add(parent,item);}
    private void refreshAgenda(){if(agenda==null||homeAgenda==null||tripAgenda==null||countToday==null)return;agenda.removeAllViews();homeAgenda.removeAllViews();tripAgenda.removeAllViews();countToday.setText("—");countPending.setText("—");incomeToday.setText("—");
        if(!hasPerms()||selected<0){for(LinearLayout list:new LinearLayout[]{agenda,homeAgenda,tripAgenda})empty(list,"Conecta tu calendario para ver tus viajes.",true);return;}
        try{long now=System.currentTimeMillis();LocalDate today=LocalDate.now(zone);long dayStart=today.atStartOfDay(zone).toInstant().toEpochMilli(),dayEnd=today.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli();List<Event> all=events(dayStart,now+30L*86400000,true);int count=0,pending=0,shown=0,tripCount=0,agendaCount=0;java.math.BigDecimal income=java.math.BigDecimal.ZERO;
            for(Event e:all){boolean trip=isTrip(e);if(trip&&e.begin>=dayStart&&e.begin<dayEnd){count++;if(e.end>now)pending++;String amount=fare(e);if(!amount.isEmpty())try{income=income.add(new java.math.BigDecimal(amount.replace(',','.')));}catch(NumberFormatException ignored){}}
                if(e.end<=now)continue;eventRow(agenda,e,true);agendaCount++;if(trip){eventRow(tripAgenda,e,false);tripCount++;if(shown<3){eventRow(homeAgenda,e,false);shown++;}}}
            countToday.setText(Integer.toString(count));countPending.setText(Integer.toString(pending));incomeToday.setText(money(income));if(agendaCount==0)empty(agenda,"No hay eventos próximos.",false);if(tripCount==0){empty(homeAgenda,"No hay viajes próximos. Agenda uno con Gemini.",false);empty(tripAgenda,"Aún no hay viajes programados.",false);}
        }catch(Exception e){for(LinearLayout list:new LinearLayout[]{agenda,homeAgenda,tripAgenda}){list.removeAllViews();empty(list,"No se pudo leer la agenda. Actualiza el calendario.",false);}}}
    private String val(EditText e){return e.getText().toString().trim();}
    private void review(){if(!hasPerms()||selected<0){toast("Conecta un calendario primero.");return;}String o=val(origin),d=val(destination),p=val(passengers),rate=val(price),n=val(notes);if(o.isEmpty()||d.isEmpty()){toast("Escribe origen y destino.");return;}try{if(Integer.parseInt(p)<1||Integer.parseInt(p)>100)throw new Exception();if(!rate.isEmpty()&&new java.math.BigDecimal(rate).signum()<0)throw new Exception();}catch(Exception e){toast("Revisa pasajeros y tarifa.");return;}if(!end.isAfter(start)||millis(start)<System.currentTimeMillis()){toast("La salida debe ser futura y el fin posterior.");return;}long a=millis(start),b=millis(end),cal=selected;String title=PREFIX+o+" → "+d;String desc="Origen: "+o+"\nDestino: "+d+"\nPasajeros: "+p+"\nTarifa: "+(rate.isEmpty()?"Pendiente":"$"+rate)+(n.isEmpty()?"":"\nNotas: "+n);StringBuilder warning=new StringBuilder();try{for(Event e:events(a,b,false))if(e.begin<b&&e.end>a)warning.append("\n• ").append(e.title==null?"Evento":e.title);}catch(Exception e){toast("No se pudo comprobar disponibilidad; no se ha guardado.");return;}new AlertDialog.Builder(this).setTitle(warning.length()>0?"Atención: hay eventos solapados":"Confirmar viaje").setMessage(title+"\n"+stamp(a)+" – "+stamp(b)+"\n"+desc+(warning.length()>0?"\n\nCoincidencias en calendarios visibles:"+warning:"\n\nSin coincidencias en calendarios visibles.")).setNegativeButton("Volver",null).setPositiveButton(warning.length()>0?"Guardar de todas formas":"Guardar",(dialog,which)->save(cal,a,b,title,o,desc)).show();}
    private void save(long cal,long a,long b,String title,String location,String desc){try{ContentValues values=new ContentValues();values.put(Events.CALENDAR_ID,cal);values.put(Events.TITLE,title);values.put(Events.DTSTART,a);values.put(Events.DTEND,b);values.put(Events.EVENT_TIMEZONE,zone.getId());values.put(Events.EVENT_LOCATION,location);values.put(Events.DESCRIPTION,desc);values.put(Events.HAS_ALARM,1);Uri u=getContentResolver().insert(Events.CONTENT_URI,values);if(u==null)throw new IllegalStateException("No se creó el evento");boolean reminder=true;try{ContentValues r=new ContentValues();r.put(Reminders.EVENT_ID,ContentUris.parseId(u));r.put(Reminders.MINUTES,30);r.put(Reminders.METHOD,Reminders.METHOD_ALERT);reminder=getContentResolver().insert(Reminders.CONTENT_URI,r)!=null;}catch(Exception e){reminder=false;}toast(reminder?"Viaje guardado con recordatorio de 30 minutos.":"Viaje guardado; no se pudo crear el recordatorio.");origin.setText("");destination.setText("");passengers.setText("");price.setText("");notes.setText("");refreshAgenda();}catch(Exception e){toast("No se pudo guardar: "+e.getMessage());}}
    private void openEvent(Event e){try{Intent i=new Intent(Intent.ACTION_VIEW,ContentUris.withAppendedId(Events.CONTENT_URI,e.id));i.putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME,e.begin);i.putExtra(CalendarContract.EXTRA_EVENT_END_TIME,e.end);startActivity(i);}catch(Exception ex){toast("No hay aplicación de calendario compatible.");}}
    private void openAssistant(){try{startActivity(new Intent(Intent.ACTION_ASSIST));}catch(Exception e){openUrl("https://gemini.google.com/app");}}
    private void openUrl(String url){try{startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(url)));}catch(Exception e){toast("No hay aplicación para abrir el enlace.");}}
    private void copy(String s){((android.content.ClipboardManager)getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("Comando Gemini",s));toast("Comando copiado. Pégalo en Gemini.");}
    private void toast(String s){Toast.makeText(this,s,Toast.LENGTH_LONG).show();}
    private void voice(){Intent i=new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);i.putExtra(RecognizerIntent.EXTRA_LANGUAGE,"es-SV");try{startActivityForResult(i,VOICE);}catch(Exception e){toast("No hay servicio de dictado disponible.");}}
    @Override protected void onActivityResult(int req,int result,Intent data){super.onActivityResult(req,result,data);if(req==VOICE&&result==RESULT_OK&&data!=null){ArrayList<String> words=data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);if(words!=null&&!words.isEmpty())prompt.setText(words.get(0));}}
    private void settings(){LinearLayout l=vertical();l.setPadding(dp(20),dp(10),dp(20),dp(10));EditText endpoint=field("https://...workers.dev",InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_URI);endpoint.setText(prefs.getString("endpoint",""));EditText token=field("Token de acceso al servidor",InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD);token.setText(prefs.getString("token",""));add(l,endpoint);add(l,token);new AlertDialog.Builder(this).setTitle("API Gemini opcional").setView(l).setNegativeButton("Cancelar",null).setPositiveButton("Guardar",(a,b)->{String url=val(endpoint);if(!url.isEmpty()&&!url.startsWith("https://")){toast("Se requiere HTTPS.");return;}prefs.edit().putString("endpoint",url).putString("token",val(token)).apply();toast("Configuración guardada.");}).show();}
    private void interpret(){String message=val(prompt),endpoint=prefs.getString("endpoint",""),token=prefs.getString("token","");if(busy)return;if(message.isEmpty()){toast("Escribe o dicta un mensaje.");return;}if(endpoint.isEmpty()||token.isEmpty()){toast("Configura la API opcional o utiliza Gemini del celular.");return;}new AlertDialog.Builder(this).setTitle("Enviar mensaje a Gemini").setMessage("El texto se enviará al servidor configurado y a Google Gemini. Evita datos personales innecesarios. No se guardará ningún viaje automáticamente.").setNegativeButton("Cancelar",null).setPositiveButton("Continuar",(x,y)->{busy=true;new Thread(()->{HttpURLConnection c=null;try{c=(HttpURLConnection)new URL(endpoint).openConnection();c.setInstanceFollowRedirects(false);c.setConnectTimeout(15000);c.setReadTimeout(30000);c.setRequestMethod("POST");c.setDoOutput(true);c.setRequestProperty("Content-Type","application/json");c.setRequestProperty("Authorization","Bearer "+token);JSONObject request=new JSONObject().put("message",message);try(OutputStream s=c.getOutputStream()){s.write(request.toString().getBytes(StandardCharsets.UTF_8));}int code=c.getResponseCode();if(code!=200)throw new IOException("HTTP "+code);StringBuilder raw=new StringBuilder();try(BufferedReader r=new BufferedReader(new InputStreamReader(c.getInputStream(),StandardCharsets.UTF_8))){String line;while((line=r.readLine())!=null){raw.append(line);if(raw.length()>20000)throw new IOException("Respuesta demasiado grande");}}JSONObject j=new JSONObject(raw.toString());runOnUiThread(()->{busy=false;if(isFinishing())return;applyDraft(j);});}catch(Exception e){runOnUiThread(()->{busy=false;toast("Gemini no respondió: "+e.getMessage());});}finally{if(c!=null)c.disconnect();}}).start();}).show();}
    private String jsonText(JSONObject j,String key){return j.isNull(key)?"":j.optString(key,"");}
    private void applyDraft(JSONObject j){if(j.optString("status").equals("clarify")){toast(j.optString("question","Faltan datos del viaje."));return;}try{if(!j.optString("status").equals("draft"))throw new Exception();LocalDateTime a=LocalDateTime.parse(j.getString("start")),b=LocalDateTime.parse(j.getString("end"));if(!b.isAfter(a))throw new Exception();origin.setText(jsonText(j,"origin"));destination.setText(jsonText(j,"destination"));passengers.setText(jsonText(j,"passengers"));price.setText(jsonText(j,"price"));notes.setText(jsonText(j,"notes"));start=a;end=b;updateTimes();showPage(3);toast("Borrador preparado. Revisa los campos y confirma.");}catch(Exception e){toast("Gemini devolvió datos incompletos o inválidos. No se guardó nada.");}}
}
