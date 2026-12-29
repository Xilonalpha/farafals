import com.synthesis.data.repository.ScholarlyIdentity as D
fun main() {
 check(D.doi("10.1234/A") == D.doi("https://doi.org/10.1234/a"))
 check(D.doi("10.1234/a/b") != D.doi("10.1234/a_b"))
 check(D.doi("10.1234/Á") != D.doi("10.1234/á"))
 check(D.doi("https://doi.org/10.1234/a%23b") == "10.1234/a#b")
 check(D.doi(D.url("10.1234/a#b")) == "10.1234/a#b")
 check(D.doi("https://evil.org/10.1234/a") == null)
 check(D.doi("https://doi.org/10.1234/a?x=1") == null)
 check(D.doi("10.1234/") == null)
 println("8/8 PASS")
}
