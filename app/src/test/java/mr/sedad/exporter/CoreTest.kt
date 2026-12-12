package mr.sedad.exporter
import org.junit.Test
class CoreTest { @Test fun coreChecks() { check(CoreChecks.run() >= 32) } }
