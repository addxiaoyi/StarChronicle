package dev.starcore.starcore.social.simulation;
import static org.mockito.Mockito.*;
import dev.starcore.starcore.core.database.*;
import java.nio.file.*;
import java.sql.*;
import java.util.*;
import org.bukkit.Server;
import org.bukkit.plugin.java.JavaPlugin;
import org.sqlite.SQLiteDataSource;

/** Old binary produces actual legacy source rows and file batches. */
public class InfluenceOperationLegacyProbe {
  static final UUID A=new UUID(0,1),B=new UUID(0,2),C=new UUID(0,3);
  static void require(boolean value,String message){if(!value)throw new AssertionError(message);}
  static DatabaseService database(Path root)throws Exception{
    var d=mock(DatabaseService.class);var source=new SQLiteDataSource();source.setUrl("jdbc:sqlite:"+root.resolve("influence.db"));
    when(d.isRunning()).thenReturn(true);when(d.dataSource()).thenReturn(Optional.of(source));when(d.settings()).thenReturn(DatabaseSettings.disabled());
    doAnswer(inv->{try(var c=source.getConnection();var s=c.createStatement()){s.execute(inv.getArgument(0));}return true;}).when(d).execute(anyString());
    when(d.query(anyString(),any())).thenAnswer(inv->{java.util.function.Function<ResultSet,?> mapper=inv.getArgument(1);try(var c=source.getConnection();var s=c.createStatement();var r=s.executeQuery(inv.getArgument(0))){return mapper.apply(r);}});
    when(d.query(anyString(),any(),any(Object[].class))).thenAnswer(inv->{java.util.function.Function<ResultSet,?> mapper=inv.getArgument(1);try(var c=source.getConnection();var s=c.prepareStatement(inv.getArgument(0))){Object[] args=(Object[])inv.getRawArguments()[2];for(int i=0;i<args.length;i++)s.setObject(i+1,args[i]);try(var r=s.executeQuery()){return mapper.apply(r);}}});
    return d;
  }
  public static void main(String[] args)throws Exception{
    String phase=args[0];Path root=Path.of(args[1]);boolean sql=Boolean.parseBoolean(args[2]);Files.createDirectories(root);
    var p=mock(JavaPlugin.class);when(p.getDataFolder()).thenReturn(root.toFile());when(p.getServer()).thenReturn(mock(Server.class));when(p.getLogger()).thenReturn(java.util.logging.Logger.getAnonymousLogger());
    var graph=mock(RelationshipNetwork.class);when(graph.getFriends(A)).thenReturn(Set.of(B));when(graph.getFriends(B)).thenReturn(Set.of(C));
    DatabaseService database=sql?database(root):null;
    if(phase.equals("reject")){
      boolean failed=false;try{new SocialInfluenceServiceImpl(p,null,graph,database).shutdown();}catch(IllegalStateException expected){failed=true;}require(failed,"Old file binary rejects v2");
    }else{
      var service=new SocialInfluenceServiceImpl(p,null,graph,database);
      try{
        if(phase.equals("write")){service.addInfluence(A,20,"old source");service.addInfluence(A,-3,null);require(service.getInfluence(A)==17&&service.getInfluence(B)==10&&service.getInfluence(C)==5,"Legacy directed propagation and negative change");if(!sql)Files.copy(root.resolve("social-simulation/influence-state.yml"),root.resolve("legacy-file-before.yml"));}
        else if(phase.equals("append")){require(service.getInfluence(A)==34,"New state readable by old SQL binary");service.addInfluence(A,-1,"old append");}
        else throw new IllegalArgumentException(phase);
      }finally{service.shutdown();}
    }
    System.out.println("{\"verified\":true,\"server_started\":false}");
  }
}
