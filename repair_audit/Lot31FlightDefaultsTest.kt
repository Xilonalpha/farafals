import com.synthesis.domain.model.flight.*
fun main() {
 val e = FlightSystemEnvironment(memoryFootprintMb=1, parallelCoresCount=1)
 check(!e.faultToleranceActive); check(!e.offlineAutonomyActive)
 check(!FlightProtocolCompliance().schemasImplementedLocally)
 check(FlightProtocolCompliance(schemasImplementedLocally=true).schemasImplementedLocally)
 println("4/4 PASS")
}
