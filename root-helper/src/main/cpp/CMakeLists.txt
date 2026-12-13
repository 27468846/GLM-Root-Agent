cmake_minimum_required(VERSION 3.22.1)
project(root_helper)

add_library(root_helper SHARED helper.cpp)

find_library(log-lib log)
target_link_libraries(root_helper ${log-lib})
