import java.awt.image.BufferedImage;
import java.io.File;
import javax.imageio.ImageIO;
public class GenerateCompatibilityImages {
 public static void main(String[] args) throws Exception {
  var rgb=new BufferedImage(24,12,BufferedImage.TYPE_INT_RGB);
  var rgba=new BufferedImage(24,12,BufferedImage.TYPE_INT_ARGB);
  for(int y=0;y<12;y++)for(int x=0;x<24;x++) {
   int color=x<12?0xD94848:0x2878C8;
   rgb.setRGB(x,y,0xff000000|color);
   rgba.setRGB(x,y,((x+y)%3==0?0:160)<<24|color);
  }
  ImageIO.write(rgb,"jpeg",new File(args[0]+"/two-color.jpg"));
  ImageIO.write(rgba,"png",new File(args[0]+"/alpha-checker.png"));
 }
}
