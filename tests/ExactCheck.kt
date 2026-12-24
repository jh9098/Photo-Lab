import com.photolab.personal.data.*
import java.io.ByteArrayInputStream
fun exactCheck(){
 fun hash(s:String,n:Long=s.length.toLong())=ExactCore.digest(ByteArrayInputStream(s.toByteArray()),n)
 check(hash("abc")=="ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad")
 check(hash("abc")!=hash("abd"));check(hash("abc",2)==null);check(hash("abc",4)==null)
 val h=hash("abc")!!;val a=ExactItem("a",3);val b=ExactItem("b",3,true);val c=ExactItem("c",3,false,true)
 val g=ExactCore.groups(listOf(a to h,b to h,c to h)).single();check(g.keep==b);check(g.potentialBytes==6L)
 check(ExactCore.groups(listOf(a to h,c to h)).single().keep==c)
 check(ExactCore.groups(listOf(a to h,b to hash("abd")!!)).isEmpty())
 check(ExactCore.groups(listOf(a to h,ExactItem("d",4) to h)).isEmpty())
 println("9 checks PASS")
}
