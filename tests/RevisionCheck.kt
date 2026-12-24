import com.photolab.personal.data.RevisionPolicy
fun revisionCheck() {
 val a = RevisionPolicy.fingerprint("v1", 1, 2, null)
 check(a == RevisionPolicy.fingerprint("v1", 1, 2, null))
 check(a != RevisionPolicy.fingerprint("v2", 1, 2, null))
 check(a != RevisionPolicy.fingerprint("v1", 1, 3, null))
 check(RevisionPolicy.fingerprint("ab","c") != RevisionPolicy.fingerprint("a","bc"))
 check(RevisionPolicy.fingerprint(null) != RevisionPolicy.fingerprint(""))
 check(RevisionPolicy.reusable(a,a,null))
 check(!RevisionPolicy.reusable(a,a,"READ_FAILED"))
 check(!RevisionPolicy.reusable(null,a,null))
 println("8 checks PASS")
}
