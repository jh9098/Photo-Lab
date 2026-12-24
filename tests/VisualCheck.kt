import com.photolab.personal.data.*
import kotlin.random.Random
fun visualCheck(){
 val rng=Random(42);val a=IntArray(1024){rng.nextInt(0x1000000)};val f=VisualCore.feature(a,1.0)
 check(VisualCore.score(f,f)>.999);check(VisualCore.score(f,VisualCore.feature(a,2.0))==0.0)
 val b=VisualCore.feature(IntArray(1024){rng.nextInt(0x1000000)},1.0);check(VisualCore.score(f,b)<.97)
 val flat=VisualCore.feature(IntArray(1024){0x777777},1.0);check(VisualCore.score(flat,flat)==0.0)
 val index=HammingIndex();val hashes=List(1000){rng.nextLong()};hashes.forEachIndexed{i,h->index.add(h,i)}
 for(h in hashes.take(100)){check(index.find(h,8).toSet()==hashes.indices.filter{VisualCore.distance(h,hashes[it])<=8}.toSet())}
 println("104 checks PASS")
}
