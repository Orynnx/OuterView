import org.orynnx.outerview.core.internal.RearWallpaperPackageValidator;
class Inspect {
 public static void main(String[] args) {
  System.out.println(RearWallpaperPackageValidator.INSTANCE.inspect(new java.io.File(args[0])));
 }
}
