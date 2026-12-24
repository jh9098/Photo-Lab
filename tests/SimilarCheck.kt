import com.photolab.personal.data.*
fun similarCheck(){
 val items=(1..40).map{SimilarItem("$it",null,it.toLong(),false,false,100)}
 fun e(a:Int,b:Int)=VisualPair("$a","$b",.9)
 check(SimilarCore.classify(.79,true)==null)
 check(SimilarCore.classify(.81,true)=="C")
 check(SimilarCore.classify(.81,false)==null)
 check(SimilarCore.classify(.98,false)=="B")
 val chain=SimilarCore.groups(items,listOf(e(1,2),e(2,3)),"C")
 check(chain.size==1 && chain[0].members.size==2)
 check(chain[0].keep.id=="3")
 check(SimilarCore.groups(items,listOf(e(1,2)),"C",setOf("1")).isEmpty())
 val all=(1..40).flatMap{a->(a+1..40).map{b->e(a,b)}}
 val groups=SimilarCore.groups(items,all,"C")
 check(groups.map{it.members.size}==listOf(30,10))
 check(groups.flatMap{it.members}.map{it.id}.distinct().size==40)
 check(SimilarCore.groups(items,listOf(e(1,2),e(2,3),e(1,3)),"C").single().members.size==3)
 println("10 checks PASS")
}
