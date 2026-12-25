fun koop.engine.Build.build() {
  val root = module("root")
  val host = root.lib("host")
  root.lib("wire") { uses(host) }
  root.lib("engine") { uses(host) }
}
