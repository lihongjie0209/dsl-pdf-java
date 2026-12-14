ARG BASE_IMAGE=quay.io/pypa/manylinux2014_x86_64@sha256:87d00d62fe5a878c2ac82a1b6dd025b930ff665db6204298eff11f5d13cd0c35
FROM ${BASE_IMAGE}
COPY rpms/ /tmp/native-toolchain-rpms/
RUN cd /tmp/native-toolchain-rpms \
    && sha256sum -c SHA256SUMS \
    && rpm -Uvh ./*.rpm \
    && rm -rf /tmp/native-toolchain-rpms
ENV CC=/opt/rh/devtoolset-11/root/usr/bin/gcc
ENV CXX=/opt/rh/devtoolset-11/root/usr/bin/g++
ENV PATH=/opt/rh/devtoolset-11/root/usr/bin:/usr/local/bin:/usr/bin:/bin
RUN printf '#include <bit>\n#include <concepts>\ntemplate<typename T> concept Integer = std::integral<T>;\nint main(){static_assert(Integer<unsigned>); return std::bit_cast<unsigned>(1.0f)==1065353216u && std::bit_width(42u)==6 ? 0 : 1;}\n' > /tmp/cxx20-probe.cpp \
    && "$CXX" -std=c++20 /tmp/cxx20-probe.cpp -o /tmp/cxx20-probe \
    && /tmp/cxx20-probe \
    && rm -f /tmp/cxx20-probe /tmp/cxx20-probe.cpp \
    && "$CXX" --version \
    && ldd --version
