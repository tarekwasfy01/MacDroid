// Copyright (c) 2026 Tarek Wasfy
#include <metal_stdlib>
using namespace metal;

kernel void macdroidSmokeKernel(device uint *values [[buffer(0)]],
                                uint index [[thread_position_in_grid]]) {
    values[index] = index;
}
