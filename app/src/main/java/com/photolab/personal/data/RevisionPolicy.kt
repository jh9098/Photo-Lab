package com.photolab.personal.data

object RevisionPolicy {
 fun fingerprint(vararg fields: Any?): String = fields.joinToString("") { value ->
  if (value == null) "-1:" else value.toString().let { "${it.length}:$it" }
 }
 fun reusable(old: String?, current: String, issue: String?): Boolean = old == current && issue == null
}
