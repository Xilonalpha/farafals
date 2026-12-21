"""Load adjacent audit scripts named with dashes."""
import importlib.util
import sys
from pathlib import Path


def load(filename):
    spec=importlib.util.spec_from_file_location(filename,Path(__file__).with_name(filename+'.py'))
    module=importlib.util.module_from_spec(spec)
    sys.modules[spec.name]=module
    spec.loader.exec_module(module)
    return module
