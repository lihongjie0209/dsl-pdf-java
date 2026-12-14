import importlib.util
import io
import json
from pathlib import Path
import tarfile
import tempfile
import unittest
from unittest import mock

SPEC=importlib.util.spec_from_file_location('build_native',Path(__file__).parents[1]/'build_native.py')
native=importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(native)

class NativeBuildTest(unittest.TestCase):
    def test_supported_platforms_and_arch_aliases(self):
        for system,machine,expected in [('Linux','x86_64','linux-x64'),('Linux','aarch64','linux-arm64'),('Windows','AMD64','windows-x64'),('Darwin','x86_64','macos-x64'),('Darwin','arm64','macos-arm64')]:
            self.assertEqual(expected,native.host_platform(system,machine))
        for system,machine in [('Windows','arm64'),('Linux','i686'),('FreeBSD','amd64')]:
            with self.assertRaisesRegex(ValueError,'Unsupported'):native.host_platform(system,machine)
    def test_expected_library_names(self):
        self.assertEqual('yoga.dll',native.library_names('windows-x64')['yoga'])
        self.assertEqual('libharfbuzz.so',native.library_names('linux-arm64')['harfbuzz'])
        self.assertEqual('libyoga.dylib',native.library_names('macos-arm64')['yoga'])
    def test_pins_are_immutable_and_complete(self):
        pins=native.read_pins()
        self.assertEqual('3.2.1',pins['yoga']['version']);self.assertEqual('8.3.0',pins['harfbuzz']['version'])
        self.assertEqual('894a1f72ee93a1fd8dc1d9218cb3fd8f048be29a',pins['harfbuzz']['commit'])
    def test_invalid_source_pin_is_rejected(self):
        with tempfile.TemporaryDirectory() as d:
            pins=native.read_pins();pins['yoga']['sha256']='bad';file=Path(d)/'pins.json';file.write_text(json.dumps(pins))
            with self.assertRaisesRegex(ValueError,'Invalid source pin'):native.read_pins(file)
    def test_corrupted_cached_archive_fails_without_network(self):
        with tempfile.TemporaryDirectory() as d:
            pin=native.read_pins()['yoga'];file=Path(d)/f'yoga-{pin["revision"]}.tar.gz';file.write_bytes(b'corrupted')
            with mock.patch.object(native.urllib.request,'urlopen',side_effect=AssertionError('Network must not run')):
                with self.assertRaisesRegex(ValueError,'Cached source checksum mismatch'):native.verified_archive('yoga',pin,d)
    def make_archive(self,file,members):
        with tarfile.open(file,'w:gz') as archive:
            for name,data in members:
                member=tarfile.TarInfo(name);member.size=len(data);member.mtime=1234567890;archive.addfile(member,io.BytesIO(data))
    def test_archive_refresh_removes_stale_source_and_restores_edited_file(self):
        with tempfile.TemporaryDirectory() as d:
            root=Path(d);archive=root/'source.tar.gz';self.make_archive(archive,[('official/source.cpp',b'official')]);destination=root/'unpacked'
            native.extract_verified(archive,destination);(destination/'source.cpp').write_bytes(b'tampered');(destination/'extra.cpp').write_bytes(b'extra')
            native.extract_verified(archive,destination)
            self.assertEqual(b'official',(destination/'source.cpp').read_bytes());self.assertFalse((destination/'extra.cpp').exists())
            self.assertGreater((destination/'source.cpp').stat().st_mtime,1234567890)
    def test_archive_path_traversal_rejected_without_touching_existing_sources(self):
        for name in ['../escaped','/absolute','C:/drive-escape','official/../../escaped','official\\windows-escape']:
            with self.subTest(name=name),tempfile.TemporaryDirectory() as d:
                root=Path(d);archive=root/'source.tar.gz';self.make_archive(archive,[(name,b'bad')]);destination=root/'existing';destination.mkdir();(destination/'keep').write_bytes(b'keep')
                with self.assertRaisesRegex(ValueError,'Unsafe source archive path'):native.extract_verified(archive,destination)
                self.assertEqual(b'keep',(destination/'keep').read_bytes())
    def test_target_mismatch_fails_before_output_creation(self):
        with tempfile.TemporaryDirectory() as d,mock.patch.object(native,'host_platform',return_value='linux-x64'):
            target=Path(d)/'output'
            args=native.argparse.Namespace(output=str(target),platform='windows-x64',cache=None,jobs=1,generator=None,max_glibc=None)
            with self.assertRaisesRegex(ValueError,'Cannot label host'):native.build(args)
            self.assertFalse(target.exists())
    def test_missing_cmake_has_actionable_failure_without_output(self):
        with tempfile.TemporaryDirectory() as d,mock.patch.object(native.shutil,'which',return_value=None):
            target=Path(d)/'output';args=native.argparse.Namespace(output=str(target),platform=None,cache=None,jobs=1,generator=None,max_glibc=None)
            with self.assertRaisesRegex(RuntimeError,'CMake is required only'):native.build(args)
            self.assertFalse(target.exists())
    def test_toolchain_flag_changes_invalidate_cache_but_identical_configuration_reuses_it(self):
        with tempfile.TemporaryDirectory() as d:
            root=Path(d);output=root/'output';cache=root/'cache';sources={}
            for engine,license in [('yoga','LICENSE'),('harfbuzz','COPYING')]:
                source=root/engine;source.mkdir();(source/license).write_text('upstream license');sources[engine]=source
            (sources['harfbuzz']/'src/ms-use').mkdir(parents=True)
            (sources['harfbuzz']/'src/ms-use/COPYING').write_text('upstream additional license')
            args=native.argparse.Namespace(output=str(output),platform='linux-x64',cache=str(cache),jobs=1,generator=None,max_glibc=None)
            def run(command,**kwargs):
                if '-B' in command:Path(command[command.index('-B')+1]).mkdir(parents=True,exist_ok=True)
                if '--build' in command:
                    for name in native.library_names('linux-x64').values():(output/name).write_bytes(b'test binary')
            def extract(archive,destination):return sources['yoga' if 'yoga-' in str(destination) else 'harfbuzz']
            with mock.patch.object(native,'host_platform',return_value='linux-x64'), mock.patch.object(native.platform,'libc_ver',return_value=('glibc','2.39')), mock.patch.object(native.shutil,'which',side_effect=lambda name:'/tools/cmake' if name=='cmake' else None), mock.patch.object(native.subprocess,'check_output',return_value='cmake test'), mock.patch.object(native,'verified_archive',return_value=root/'verified.tar.gz'), mock.patch.object(native,'extract_verified',side_effect=extract), mock.patch.object(native,'run',side_effect=run), mock.patch.object(native,'audit_libraries',return_value={'dependencyInspection':{}}), mock.patch.dict(native.os.environ,{'CXXFLAGS':'-O2'}):
                native.build(args)
                marker=cache/'cmake/linux-x64/keep-marker';marker.write_text('keep on unchanged configuration')
                native.build(args);self.assertTrue(marker.exists())
                with mock.patch.dict(native.os.environ,{'CXXFLAGS':'-O3'}):native.build(args)
                self.assertFalse(marker.exists(),'Changed compiler flags must discard stale CMake state')

    def test_glibc_ceiling_records_compatibility_and_rejects_newer_symbols(self):
        audit={'dependencyInspection':{'yoga':{'requiredGlibc':'2.38'},'harfbuzz':{'requiredGlibc':'2.28'}}}
        native.check_glibc_ceiling(audit,'2.38')
        with self.assertRaisesRegex(ValueError,'above release ceiling'):native.check_glibc_ceiling(audit,'2.28')
        with self.assertRaisesRegex(ValueError,'Invalid'):native.check_glibc_ceiling(audit,'latest')

if __name__=='__main__':unittest.main()
