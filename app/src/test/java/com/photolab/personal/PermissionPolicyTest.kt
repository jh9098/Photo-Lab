package com.photolab.personal
import org.junit.Test
import org.junit.Assert.assertEquals
class PermissionPolicyTest {
 @Test fun legacy() { assertEquals(PhotoScope.FULL, PermissionPolicy.resolve(32,true,false,false)) }
 @Test fun full() { assertEquals(PhotoScope.FULL, PermissionPolicy.resolve(35,false,true,true)) }
 @Test fun partial() { assertEquals(PhotoScope.PARTIAL, PermissionPolicy.resolve(34,false,false,true)) }
 @Test fun denied() { assertEquals(PhotoScope.DENIED, PermissionPolicy.resolve(35,false,false,false)) }
 @Test fun unsupportedPartial() { assertEquals(PhotoScope.DENIED, PermissionPolicy.resolve(33,false,false,true)) }
}
