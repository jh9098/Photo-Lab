package com.photolab.personal
import org.junit.Test
import org.junit.Assert.assertEquals
class PermissionPolicyTest {
 @Test fun legacy() { assertEquals(PhotoScope.FULL, PermissionPolicy.resolve(32,true,false,false)) }
 @Test fun full() { assertEquals(PhotoScope.FULL, PermissionPolicy.resolve(35,false,true,true)) }
 @Test fun partial() { assertEquals(PhotoScope.PARTIAL, PermissionPolicy.resolve(34,false,false,true)) }
 @Test fun denied() { assertEquals(PhotoScope.DENIED, PermissionPolicy.resolve(35,false,false,false)) }
 @Test fun unsupportedPartial() { assertEquals(PhotoScope.DENIED, PermissionPolicy.resolve(33,false,false,true)) }
 @Test fun android14ImagesGrantedIsFull() { assertEquals(PhotoScope.FULL, PermissionPolicy.resolve(34,false,true,false)) }
 @Test fun android14LegacyFlagIsIgnored() { assertEquals(PhotoScope.DENIED, PermissionPolicy.resolve(34,true,false,false)) }
 @Test fun android12NeedsLegacyGrant() { assertEquals(PhotoScope.DENIED, PermissionPolicy.resolve(32,false,true,true)) }
 @Test fun android10LegacyGrantIsFull() { assertEquals(PhotoScope.FULL, PermissionPolicy.resolve(29,true,false,false)) }
 @Test fun android10DeniedWithoutAnyGrant() { assertEquals(PhotoScope.DENIED, PermissionPolicy.resolve(29,false,false,false)) }
 @Test fun android13VideoNeedsVideoGrant() { assertEquals(true, PermissionPolicy.videoResolve(33,false,true)); assertEquals(false, PermissionPolicy.videoResolve(33,true,false)) }
 @Test fun android14VideoIgnoresLegacyAndPhotoGrants() { assertEquals(true, PermissionPolicy.videoResolve(34,false,true)); assertEquals(false, PermissionPolicy.videoResolve(34,true,false)) }
 @Test fun android12VideoFollowsLegacyGrant() { assertEquals(true, PermissionPolicy.videoResolve(32,true,false)); assertEquals(false, PermissionPolicy.videoResolve(32,false,true)) }
 @Test fun android10VideoFollowsLegacyGrant() { assertEquals(true, PermissionPolicy.videoResolve(29,true,false)); assertEquals(false, PermissionPolicy.videoResolve(29,false,false)) }
}
