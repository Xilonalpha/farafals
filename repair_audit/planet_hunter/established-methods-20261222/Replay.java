import java.util.Scanner;
import com.synthesis.engine.xilon.WotanBiweight;
class Replay {
 public static void main(String[] args) {
    Scanner sc=new Scanner(System.in); sc.useLocale(java.util.Locale.US);
    int n=sc.nextInt(); double w=sc.nextDouble(), gap=sc.nextDouble();
    double[] time=new double[n], flux=new double[n];
    for(int i=0;i<n;i++){time[i]=sc.nextDouble();flux[i]=sc.nextDouble();}
    for(double d:WotanBiweight.trend(time,flux,w,gap,()->{}))System.out.println(d);
 }
}
