package app.rinmado.palette;
public final class HomeActivity extends PaletteActivity {
 @Override public void onCreate(android.os.Bundle ignored){super.onCreate(null);}
 @Override public void onResume(){
  super.onResume();
  if(!getSystemService(android.app.role.RoleManager.class).isRoleHeld(android.app.role.RoleManager.ROLE_HOME))finish();
 }
}
