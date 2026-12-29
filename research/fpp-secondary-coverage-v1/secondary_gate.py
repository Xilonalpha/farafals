"""Research-only secondary coverage gate for exact TRICERATOPS 1.1.0.
No source installation is changed. Only two ordinary-EB likelihood references
in a scoped, single-threaded experiment are rebound from pinned original code.
No FPP/NFPP estimator. Missing secondary measurement is not a nondetection.
"""
import ast
import contextlib
import dataclasses
import hashlib
import math
import re
import textwrap

ORIGINAL_LIKELIHOODS_SHA256 = "29935ef86963fa7beefac9d2c528daad0a1cc93019eafe192ae9c0da62a6b2d6"
ORIGINAL_MARGINAL_SHA256 = "45a476ea8a17453580e9f561626c229c70920c839f6837ead4804e59c43659f9"
SHA = re.compile(r"[0-9a-f]{64}")
NAMES = ("lnL_EB", "lnL_EB_p")

@dataclasses.dataclass(frozen=True)
class Coverage:
    state: str
    primary_input_sha256: str
    independent_secondary_receipt_sha256: str | None = None
    all_predicted_secondary_windows_verified: bool = False
    independent_measurement_verified: bool = False
    upper_limit_fraction_in_likelihood_coordinates: float | None = None

    def validate(self):
        if not SHA.fullmatch(self.primary_input_sha256):
            raise ValueError("PRIMARY_PROVENANCE")
        if self.state == "LEGACY_REFERENCE":
            if (self.independent_secondary_receipt_sha256 is not None
                or self.all_predicted_secondary_windows_verified
                or self.independent_measurement_verified
                or self.upper_limit_fraction_in_likelihood_coordinates is not None):
                raise ValueError("LEGACY_REFERENCE_MIXED_SCOPE")
        elif self.state == "UNOBSERVED_SECONDARY_INPUT":
            # Only admitted when original fixed experiment demonstrably supplied
            # primary-fold measurements, no separate secondary measurement.
            # Not a claim that eccentric secondary could never overlap this crop.
            if (self.independent_secondary_receipt_sha256 is not None
                or self.all_predicted_secondary_windows_verified
                or self.independent_measurement_verified
                or self.upper_limit_fraction_in_likelihood_coordinates is not None):
                raise ValueError("UNOBSERVED_MIXED_SCOPE")
        elif self.state == "MEASURED_NONDETECTION":
            # A separately verified observation/coverage adapter must establish
            # these facts; a syntactically valid hash alone is NOT evidence.
            # No real adapter is supplied by this experiment. This branch is
            # exercised only with explicitly synthetic coverage in tests.
            digest = self.independent_secondary_receipt_sha256
            bound = self.upper_limit_fraction_in_likelihood_coordinates
            if (not isinstance(digest, str) or not SHA.fullmatch(digest)
                or digest == self.primary_input_sha256
                or self.all_predicted_secondary_windows_verified is not True
                or self.independent_measurement_verified is not True
                or type(bound) not in (float, int) or not math.isfinite(bound)
                or not 0 < bound < 1):
                raise ValueError("MEASURED_COVERAGE_NOT_ESTABLISHED")
        else:
            raise ValueError("UNKNOWN_OR_PARTIAL_SECONDARY_COVERAGE")
        return self

def make_gate(scope, np):
    scope.validate()
    def gate(secdepth, sigma):
        if not math.isfinite(float(sigma)) or not float(sigma) > 0:
            raise ValueError("PRIMARY_SIGMA")
        if scope.state == "LEGACY_REFERENCE":
            return secdepth < 1.5 * sigma
        if scope.state == "UNOBSERVED_SECONDARY_INPUT":
            # Preserve finite forward-model requirement; only the unsupported
            # depth exclusion is neutralized. No additional likelihood data,
            # weights, priors or phase assumptions are introduced.
            # Primary-only model remains a restricted exploratory model.
            return np.isfinite(secdepth)
        # Preserve EXACT legacy gate if independent actual upper bound in this
        # model's normalized flux coordinates demonstrably supports it for all
        # predicted secondary windows. Else abstain: no automatic weaker gate.
        bound = scope.upper_limit_fraction_in_likelihood_coordinates
        if bound > 1.5 * sigma:
            raise ValueError("MEASURED_LIMIT_DOES_NOT_SUPPORT_ORIGINAL_GATE")
        return secdepth < 1.5 * sigma
    return gate

def extracted_likelihoods(original_bytes, namespace, scope):
    if hashlib.sha256(original_bytes).hexdigest() != ORIGINAL_LIKELIHOODS_SHA256:
        raise ValueError("ORIGINAL_LIKELIHOODS_SHA")
    source = original_bytes.decode("utf-8")
    tree = ast.parse(source)
    chosen = [node for node in tree.body
              if isinstance(node, ast.FunctionDef) and node.name in NAMES]
    if sorted(node.name for node in chosen) != sorted(NAMES):
        raise ValueError("ORIGINAL_FUNCTIONS")
    env = dict(namespace)
    env["_sintesys_secondary_gate"] = make_gate(scope, env["np"])
    patched = {}
    anchors = {
        "lnL_EB": ("if secdepth < 1.5*sigma:",
                   "if _sintesys_secondary_gate(secdepth, sigma):"),
        "lnL_EB_p": ("mask = (secdepth < 1.5*sigma)",
                     "mask = _sintesys_secondary_gate(secdepth, sigma)"),
    }
    for node in chosen:
        exact = ast.get_source_segment(source, node)
        old, new = anchors[node.name]
        if exact.count(old) != 1:
            raise ValueError("ORIGINAL_GATE_ANCHOR")
        updated = exact.replace(old, new, 1)
        if updated.replace(new, old, 1) != exact:
            raise ValueError("PATCH_RECONSTRUCTION")
        parsed = ast.parse(updated)
        if len(parsed.body) != 1 or parsed.body[0].name != node.name:
            raise ValueError("PATCH_SCOPE")
        code = compile(parsed, "<pinned_triceratops_secondary_scope>",
                       "exec", dont_inherit=True)
        exec(code, env)
        patched[node.name] = env[node.name]
    return tuple(patched[name] for name in NAMES)

@contextlib.contextmanager
def scoped_unobserved_likelihoods(likelihoods, marginal, scope):
    if scope.state != "UNOBSERVED_SECONDARY_INPUT":
        raise ValueError("REAL_PILOT_ONLY_UNOBSERVED_SCOPE")
    from pathlib import Path
    original = Path(likelihoods.__file__).read_bytes()
    marginal_bytes = Path(marginal.__file__).read_bytes()
    if hashlib.sha256(marginal_bytes).hexdigest() != ORIGINAL_MARGINAL_SHA256:
        raise ValueError("ORIGINAL_MARGINAL_SHA")
    saved = tuple(getattr(marginal, name) for name in NAMES)
    if saved != tuple(getattr(likelihoods, name) for name in NAMES):
        raise ValueError("ORIGINAL_IMPORT_BINDING")
    replacements = extracted_likelihoods(original, vars(likelihoods), scope)
    try:
        for name, fn in zip(NAMES, replacements):
            setattr(marginal, name, fn)
        yield
    finally:
        for name, fn in zip(NAMES, saved):
            setattr(marginal, name, fn)
        if tuple(getattr(marginal, name) for name in NAMES) != saved:
            raise RuntimeError("ORIGINAL_BINDING_NOT_RESTORED")
